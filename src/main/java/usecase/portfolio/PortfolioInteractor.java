package usecase.portfolio;

import entity.Account;
import entity.JournalEntry;
import entity.LedgerAccount;
import entity.LedgerBalance;
import entity.Money;
import entity.OrderSide;
import entity.Position;
import entity.Quote;
import entity.RealizedSales;
import entity.Trade;
import entity.User;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeSet;
import usecase.shared.SessionHolder;
import usecase.shared.StockDataGateway;
import usecase.shared.StockDataUnavailableException;
import usecase.tradehistory.TradeHistoryFilter;

/**
 * Shows the logged-in user what they own and how it is doing: their cash, each holding with
 * its adjusted cost base, latest price, market value and unrealized profit or loss, and the
 * totals.
 *
 * <p>Cash is never stored; it is calculated from the ledger, like the buy and sell use cases
 * do. The cost of each holding comes from its {@link Position}, which adds the cost of every
 * purchase and takes off a proportional share on every sale. Prices come from the stock data
 * gateway, one quote per holding. If a quote can't be fetched, that holding is counted at what
 * was paid for it and named in the result, so the rest of the portfolio still shows.
 *
 * <p>Today's change is how much the holdings' value moved since the start of today, not
 * counting money moved in or out by trading. Shares held since before today are measured from
 * yesterday's close; shares bought today are measured from what was paid for them, so buying
 * at the current price shows no change; shares sold today count what they were sold for. A
 * stock sold out today still counts, though it is no longer a holding: buying at $100 and
 * selling at $110 the same day is +$10 today.
 *
 * <p>Total value = cash + market value of the holdings.
 */
public class PortfolioInteractor implements PortfolioInputBoundary {

  /** Shown when nobody is logged in. */
  public static final String NOT_LOGGED_IN = "Please log in to see your portfolio.";

  /** Shown when the logged-in user has no trading account. */
  public static final String NO_ACCOUNT = "No account was found for this user.";

  private final PortfolioDataAccessInterface dataAccess;
  private final PortfolioOutputBoundary presenter;
  private final StockDataGateway stockData;
  private final SessionHolder sessionHolder;
  private final Clock clock;

  /**
   * Creates the interactor.
   *
   * @param dataAccess where the account and its journal entries are read from
   * @param presenter where the result is sent
   * @param stockData where the latest prices come from
   * @param sessionHolder tells whose portfolio to show
   * @param clock says when today started, in the market's time zone
   * @throws NullPointerException if any argument is null
   */
  public PortfolioInteractor(
      PortfolioDataAccessInterface dataAccess,
      PortfolioOutputBoundary presenter,
      StockDataGateway stockData,
      SessionHolder sessionHolder,
      Clock clock) {
    this.dataAccess = Objects.requireNonNull(dataAccess, "dataAccess");
    this.presenter = Objects.requireNonNull(presenter, "presenter");
    this.stockData = Objects.requireNonNull(stockData, "stockData");
    this.sessionHolder = Objects.requireNonNull(sessionHolder, "sessionHolder");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  public void execute() {
    Optional<User> user = sessionHolder.currentUser();
    if (user.isEmpty()) {
      presenter.prepareFailView(NOT_LOGGED_IN);
      return;
    }
    String userId = user.get().id();
    Optional<Account> found = dataAccess.findAccountByUserId(userId);
    if (found.isEmpty()) {
      presenter.prepareFailView(NO_ACCOUNT);
      return;
    }
    Account account = found.get();

    List<JournalEntry> entries = dataAccess.findJournalEntries(account.getId());
    Money cash = LedgerBalance.balanceOf(LedgerAccount.CASH, entries);
    Money deposited = LedgerBalance.balanceOf(LedgerAccount.CONTRIBUTED_CAPITAL, entries);
    // After commissions, the same number the realized gains report shows.
    Money realized = RealizedSales.netGain(dataAccess.findTrades(
        new TradeHistoryFilter(account.getId(), null, null, null)), entries);
    Map<String, TodaysTrades> today = todaysTrades(account.getId());

    List<PortfolioOutputData.Holding> holdings = new ArrayList<>();
    List<String> unpriced = new ArrayList<>();
    Money stocksValue = Money.ZERO;
    Money totalCost = Money.ZERO;
    Money todayChange = Money.ZERO;
    // Sorted by ticker so the table doesn't jump around between loads.
    for (String ticker : new TreeSet<>(account.getAllPositions().keySet())) {
      // Null if a sale removed it since the list was read. An account never holds an empty
      // position: it removes one once every share is sold.
      Position position = account.getPosition(ticker);
      if (position == null) {
        continue;
      }
      PortfolioOutputData.Holding holding =
          toHolding(position, today.getOrDefault(ticker, TodaysTrades.NONE));
      if (!holding.isPriced()) {
        unpriced.add(ticker);
      } else {
        todayChange = todayChange.add(holding.todayChange());
      }
      holdings.add(holding);
      stocksValue = stocksValue.add(holding.marketValue());
      totalCost = totalCost.add(holding.totalCost());
    }
    // Stocks sold out today aren't holdings any more, but their trades still moved today.
    for (Map.Entry<String, TodaysTrades> traded : today.entrySet()) {
      if (account.getPosition(traded.getKey()) == null) {
        Money change = soldOutChange(traded.getKey(), traded.getValue());
        if (change != null) {
          todayChange = todayChange.add(change);
        }
      }
    }

    Money unrealized = stocksValue.subtract(totalCost);
    Money totalValue = cash.add(stocksValue);
    Money allTime = totalValue.subtract(deposited);
    PortfolioOutputData output = new PortfolioOutputData(
        holdings, cash, stocksValue, totalCost, unrealized, percentOf(unrealized, totalCost),
        todayChange, percentOf(todayChange, totalValue.subtract(todayChange)), totalValue,
        allTime, percentOf(allTime, deposited), realized, unpriced);

    // The user may have logged out (or someone else logged in) while the prices were
    // fetched in the background. Showing them now would put the last user's money on screen.
    if (!sessionHolder.isCurrentUser(userId)) {
      return;
    }
    presenter.prepareSuccessView(output);
  }

  /** Values one position at its latest price, or at cost if the price can't be fetched. */
  private PortfolioOutputData.Holding toHolding(Position position, TodaysTrades traded) {
    String ticker = position.getTicker();
    long quantity = position.getQuantity();
    Money cost = position.getTotalCost();
    Quote quote;
    try {
      quote = stockData.getQuote(ticker);
    } catch (StockDataUnavailableException e) {
      return new PortfolioOutputData.Holding(
          ticker, quantity, position.getAverageCost(), cost, null, cost, null, null, null);
    }
    Money marketValue = times(quote.price(), quantity);
    Money gain = marketValue.subtract(cost);
    return new PortfolioOutputData.Holding(
        ticker, quantity, position.getAverageCost(), cost, quote.price(), marketValue,
        todayChange(quote, quantity, marketValue, traded), gain, percentOf(gain, cost));
  }

  /**
   * How much a holding's value moved today, leaving out the money its trades moved: its value
   * now, minus the value of the shares held at the start of today at yesterday's close, minus
   * what was paid for shares bought today, plus what shares sold today brought in.
   */
  private static Money todayChange(
      Quote quote, long quantity, Money marketValue, TodaysTrades traded) {
    long heldAtStart = Math.max(0, quantity - traded.bought() + traded.sold());
    return marketValue
        .subtract(times(quote.previousClose(), heldAtStart))
        .subtract(traded.paid())
        .add(traded.received());
  }

  /**
   * How much a stock sold out today moved today's value: what its sales brought in, minus
   * what was paid for shares bought today, minus the shares held at the start of today at
   * yesterday's close. A price is fetched only when shares were held overnight.
   *
   * @return the change, or null if shares were held overnight and their price can't be
   *     fetched; the stock is then left out, and not named as counted at cost, because it
   *     isn't a holding
   */
  private Money soldOutChange(String ticker, TodaysTrades traded) {
    long heldAtStart = Math.max(0, traded.sold() - traded.bought());
    Money roundTrip = traded.received().subtract(traded.paid());
    if (heldAtStart == 0) {
      return roundTrip;
    }
    try {
      Quote quote = stockData.getQuote(ticker);
      return roundTrip.subtract(times(quote.previousClose(), heldAtStart));
    } catch (StockDataUnavailableException e) {
      return null;
    }
  }

  /** Adds up today's buys and sells for each ticker, today starting at midnight. */
  private Map<String, TodaysTrades> todaysTrades(String accountId) {
    Instant startOfToday = LocalDate.now(clock).atStartOfDay(clock.getZone()).toInstant();
    Map<String, TodaysTrades> byTicker = new HashMap<>();
    for (Trade trade : dataAccess.findTrades(
        new TradeHistoryFilter(accountId, null, startOfToday, null))) {
      byTicker.merge(trade.ticker(), TodaysTrades.of(trade), TodaysTrades::plus);
    }
    return byTicker;
  }

  /** The shares of one ticker bought and sold today, and the money paid and received. */
  private record TodaysTrades(long bought, Money paid, long sold, Money received) {
    static final TodaysTrades NONE = new TodaysTrades(0, Money.ZERO, 0, Money.ZERO);

    static TodaysTrades of(Trade trade) {
      return trade.side() == OrderSide.BUY
          ? new TodaysTrades(trade.quantity(), trade.total(), 0, Money.ZERO)
          : new TodaysTrades(0, Money.ZERO, trade.quantity(), trade.total());
    }

    TodaysTrades plus(TodaysTrades other) {
      return new TodaysTrades(bought + other.bought, paid.add(other.paid),
          sold + other.sold, received.add(other.received));
    }
  }


  /** An amount times a number of shares. Throws rather than overflow. */
  private static Money times(Money amount, long quantity) {
    return Money.ofCents(Math.multiplyExact(amount.toCents(), quantity));
  }

  /**
   * Returns {@code part} as a percentage of {@code whole}, rounded to two decimal places, for
   * example 1.09 for 1.09%. Returns 0 when {@code whole} is not above zero, so an empty
   * portfolio shows 0.00% rather than failing.
   */
  static BigDecimal percentOf(Money part, Money whole) {
    if (!whole.isPositive()) {
      return BigDecimal.ZERO.setScale(2);
    }
    return BigDecimal.valueOf(part.toCents())
        .movePointRight(2)
        .divide(BigDecimal.valueOf(whole.toCents()), 2, RoundingMode.HALF_EVEN);
  }
}
