package usecase.portfolio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dataaccess.InMemorySessionHolder;
import entity.Account;
import entity.CommissionPolicy;
import entity.CompanyProfile;
import entity.FlatFeeCommission;
import entity.JournalEntry;
import entity.JournalEntryFactory;
import entity.Money;
import entity.OrderSide;
import entity.PricePoint;
import entity.Quote;
import entity.Stock;
import entity.Trade;
import entity.User;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import usecase.shared.StockDataGateway;
import usecase.shared.StockDataUnavailableException;
import usecase.tradehistory.TradeHistoryFilter;

/** Tests for {@link PortfolioInteractor}. */
class PortfolioInteractorTest {

  private static final Instant NOW = Instant.parse("2026-12-01T15:00:00Z");
  private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");

  /** The next day, so trades made at {@link #NOW} were made before today. */
  private static final Clock NEXT_DAY =
      Clock.fixed(Instant.parse("2026-12-02T15:00:00Z"), NEW_YORK);

  /** Later the same day, so trades made at {@link #NOW} were made today. */
  private static final Clock SAME_DAY =
      Clock.fixed(Instant.parse("2026-12-01T20:00:00Z"), NEW_YORK);

  /** Holds one account and its journal entries. */
  private static final class FakeDao implements PortfolioDataAccessInterface {
    private Optional<Account> account = Optional.of(new Account("acc-1", "u-1"));
    private final List<JournalEntry> entries = new ArrayList<>();
    private final List<Trade> trades = new ArrayList<>();
    private TradeHistoryFilter lastFilter;

    @Override
    public Optional<Account> findAccountByUserId(String userId) {
      return "u-1".equals(userId) ? account : Optional.empty();
    }

    @Override
    public List<JournalEntry> findJournalEntries(String accountId) {
      return "acc-1".equals(accountId) ? entries : List.of();
    }

    @Override
    public List<Trade> findTrades(TradeHistoryFilter filter) {
      lastFilter = filter;
      return trades.stream()
          .filter(t -> t.accountId().equals(filter.accountId()))
          .filter(t -> filter.from() == null || !t.soldAt().isBefore(filter.from()))
          .toList();
    }
  }

  /** Serves made-up quotes; a ticker with no quote fails as if the service were offline. */
  private static final class FakePrices implements StockDataGateway {
    private final Map<String, Quote> quotes = new HashMap<>();
    private Runnable whileFetching = () -> { };

    void price(String ticker, String price, String previousClose) {
      Money p = Money.of(price);
      Money prev = Money.of(previousClose);
      Money high = p.compareTo(prev) > 0 ? p : prev;
      Money low = p.compareTo(prev) > 0 ? prev : p;
      quotes.put(ticker, new Quote(ticker, p, prev, high, low, prev, NOW));
    }

    @Override
    public Quote getQuote(String ticker) throws StockDataUnavailableException {
      whileFetching.run();
      Quote quote = quotes.get(ticker);
      if (quote == null) {
        throw new StockDataUnavailableException("No price for " + ticker);
      }
      return quote;
    }

    @Override
    public List<Stock> search(String query) {
      throw new UnsupportedOperationException();
    }

    @Override
    public CompanyProfile getProfile(String ticker) {
      throw new UnsupportedOperationException();
    }

    @Override
    public List<PricePoint> getDailyHistory(String ticker, LocalDate from, LocalDate to) {
      throw new UnsupportedOperationException();
    }
  }

  /** Records what the interactor sent. */
  private static final class RecordingPresenter implements PortfolioOutputBoundary {
    private PortfolioOutputData success;
    private String failure;

    @Override
    public void prepareSuccessView(PortfolioOutputData outputData) {
      success = outputData;
    }

    @Override
    public void prepareFailView(String message) {
      failure = message;
    }
  }

  private final FakeDao dao = new FakeDao();
  private final FakePrices prices = new FakePrices();
  private final RecordingPresenter presenter = new RecordingPresenter();
  private final InMemorySessionHolder session = new InMemorySessionHolder();
  private PortfolioInteractor interactor =
      new PortfolioInteractor(dao, presenter, prices, session, NEXT_DAY);
  private int nextId;
  private Instant tradeTime = NOW;

  // ---- Done when: buy 10 at $100, buy 10 at $120, sell 5 ----

  @Test
  void execute_buyTwiceThenSell_showsCostBase1650AndAverageCost110() {
    logIn();
    deposit("10000.00");
    buy("AAPL", 10, "100.00");
    buy("AAPL", 10, "120.00");
    sell("AAPL", 5, "130.00");
    prices.price("AAPL", "130.00", "125.00");

    interactor.execute();

    PortfolioOutputData.Holding aapl = presenter.success.holdings().get(0);
    assertEquals(15L, aapl.quantity());
    assertEquals(Money.of("1650.00"), aapl.totalCost());
    assertEquals(Money.of("110.00"), aapl.averageCost());
  }

  @Test
  void execute_buyTwiceThenSell_valuesTheHoldingAtTheFakePrice() {
    logIn();
    deposit("10000.00");
    buy("AAPL", 10, "100.00");
    buy("AAPL", 10, "120.00");
    sell("AAPL", 5, "130.00");
    prices.price("AAPL", "130.00", "125.00");

    interactor.execute();

    PortfolioOutputData out = presenter.success;
    PortfolioOutputData.Holding aapl = out.holdings().get(0);
    assertEquals(Money.of("130.00"), aapl.price());
    assertEquals(Money.of("1950.00"), aapl.marketValue());
    assertEquals(Money.of("300.00"), aapl.unrealizedGain());
    assertEquals(new BigDecimal("18.18"), aapl.returnPercent());
    assertEquals(Money.of("75.00"), aapl.todayChange());
    // Cash: 10,000 - 1,000 - 1,200 + 650
    assertEquals(Money.of("8450.00"), out.cash());
    // Sold 5 that cost $550 for $650
    assertEquals(Money.of("100.00"), out.realizedGain());
  }

  @Test
  void execute_buyAndSellAtTheSamePrice_realizedIsLossOfBothCommissions() {
    logIn();
    deposit("10000.00");
    CommissionPolicy policy = new FlatFeeCommission();
    Trade bought = trade("AAPL", OrderSide.BUY, 1, "100.00");
    dao.account.orElseThrow().addPosition(bought);
    dao.trades.add(bought);
    dao.entries.add(JournalEntryFactory.forBuy("e-buy", bought.soldAt(), bought,
        policy.commissionFor(1, bought.pricePerShare())));
    Trade sold = trade("AAPL", OrderSide.SELL, 1, "100.00");
    dao.account.orElseThrow().popPosition(sold);
    dao.trades.add(sold);
    dao.entries.add(JournalEntryFactory.forSell("e-sell", sold.soldAt(), sold,
        Money.of("100.00"), policy.commissionFor(1, sold.pricePerShare())));

    interactor.execute();

    assertEquals(Money.of("-9.90"), presenter.success.realizedGain());
  }

  @Test
  void execute_totalValue_isCashPlusMarketValue() {
    logIn();
    deposit("10000.00");
    buy("AAPL", 10, "100.00");
    buy("AAPL", 10, "120.00");
    sell("AAPL", 5, "130.00");
    prices.price("AAPL", "130.00", "125.00");

    interactor.execute();

    PortfolioOutputData out = presenter.success;
    assertEquals(out.cash().add(out.stocksValue()), out.totalValue());
    assertEquals(Money.of("10400.00"), out.totalValue());
    // All time = realized $100 + unrealized $300
    assertEquals(Money.of("400.00"), out.allTimeGain());
    assertEquals(new BigDecimal("4.00"), out.allTimePercent());
  }

  // ---- Unrealized profit and loss against fake prices ----

  @Test
  void execute_severalHoldings_signedProfitAndLossPerHoldingAndInTotal() {
    logIn();
    deposit("10000.00");
    buy("TSLA", 8, "268.90");
    buy("AAPL", 10, "227.80");
    buy("NVDA", 20, "133.00");
    buy("MSFT", 5, "412.00");
    prices.price("AAPL", "232.14", "229.57");
    prices.price("MSFT", "428.50", "424.93");
    prices.price("NVDA", "138.72", "135.46");
    prices.price("TSLA", "251.30", "254.79");

    interactor.execute();

    PortfolioOutputData out = presenter.success;
    List<PortfolioOutputData.Holding> h = out.holdings();
    assertEquals(List.of("AAPL", "MSFT", "NVDA", "TSLA"),
        h.stream().map(PortfolioOutputData.Holding::ticker).toList());
    assertHolding(h.get(0), "2321.40", "43.40", "1.91", "25.70");
    assertHolding(h.get(1), "2142.50", "82.50", "4.00", "17.85");
    assertHolding(h.get(2), "2774.40", "114.40", "4.30", "65.20");
    assertHolding(h.get(3), "2010.40", "-140.80", "-6.55", "-27.92");

    assertEquals(Money.of("9248.70"), out.stocksValue());
    assertEquals(Money.of("9149.20"), out.totalCost());
    assertEquals(Money.of("99.50"), out.unrealizedGain());
    assertEquals(new BigDecimal("1.09"), out.unrealizedPercent());
    assertEquals(Money.of("80.83"), out.todayChange());
    assertEquals(Money.of("850.80"), out.cash());
    assertEquals(Money.of("10099.50"), out.totalValue());
    assertEquals(Money.ZERO, out.realizedGain());
    assertTrue(out.unpricedTickers().isEmpty());
  }

  @Test
  void execute_priceBelowCost_showsLoss() {
    logIn();
    deposit("1000.00");
    buy("TSLA", 2, "300.00");
    prices.price("TSLA", "250.00", "260.00");

    interactor.execute();

    PortfolioOutputData out = presenter.success;
    assertEquals(Money.of("-100.00"), out.unrealizedGain());
    assertEquals(new BigDecimal("-16.67"), out.unrealizedPercent());
    assertEquals(Money.of("-20.00"), out.todayChange());
    assertEquals(Money.of("900.00"), out.totalValue());
    assertEquals(Money.of("-100.00"), out.allTimeGain());
    assertEquals(new BigDecimal("-10.00"), out.allTimePercent());
  }

  @Test
  void execute_todayPercent_isTodaysMoveOverYesterdaysTotalValue() {
    logIn();
    deposit("1000.00");
    buy("AAPL", 10, "50.00");
    prices.price("AAPL", "55.00", "50.00");

    interactor.execute();

    // Yesterday: 500 cash + 500 stocks; today +50
    assertEquals(Money.of("50.00"), presenter.success.todayChange());
    assertEquals(new BigDecimal("5.00"), presenter.success.todayPercent());
  }

  // ---- Today's change when trading today ----

  @Test
  void execute_boughtTodayAtTheCurrentPrice_showsNoChangeToday() {
    // The screenshot case: bought today, price unchanged since, but below yesterday's close
    useClock(SAME_DAY);
    logIn();
    deposit("100000.00");
    buy("AAPL", 8, "344.63");
    buy("NVDA", 143, "204.64");
    prices.price("AAPL", "344.63", "348.91");
    prices.price("NVDA", "204.64", "213.66");

    interactor.execute();

    PortfolioOutputData out = presenter.success;
    assertEquals(Money.ZERO, out.holdings().get(0).todayChange());
    assertEquals(Money.ZERO, out.holdings().get(1).todayChange());
    assertEquals(Money.ZERO, out.todayChange());
    assertEquals(new BigDecimal("0.00"), out.todayPercent());
    assertEquals(Money.ZERO, out.unrealizedGain());
  }

  @Test
  void execute_boughtToday_measuresFromThePricePaidNotYesterdaysClose() {
    useClock(SAME_DAY);
    logIn();
    deposit("1000.00");
    buy("AAPL", 2, "100.00");
    prices.price("AAPL", "105.00", "110.00");

    interactor.execute();

    // Up $5 a share since buying, though down $5 since yesterday's close
    assertEquals(Money.of("10.00"), presenter.success.todayChange());
  }

  @Test
  void execute_heldSinceYesterdayAndBoughtMoreToday_measuresEachFromItsStart() {
    logIn();
    deposit("10000.00");
    buy("AAPL", 10, "100.00");
    tomorrow();
    buy("AAPL", 10, "120.00");
    prices.price("AAPL", "125.00", "115.00");

    interactor.execute();

    // 10 held: +$10 each since the close; 10 bought today: +$5 each since buying
    assertEquals(Money.of("150.00"), presenter.success.todayChange());
  }

  @Test
  void execute_heldSinceYesterdayAndSoldSomeToday_countsWhatTheSaleBroughtIn() {
    logIn();
    deposit("10000.00");
    buy("AAPL", 10, "100.00");
    tomorrow();
    sell("AAPL", 4, "104.00");
    prices.price("AAPL", "105.00", "100.00");

    interactor.execute();

    // 6 still held: +$5 each; 4 sold today: +$4 each before selling
    assertEquals(Money.of("46.00"), presenter.success.todayChange());
  }

  @Test
  void execute_boughtAndSoldEverythingToday_countsTheProfit() {
    // Codex's example: buy at $100 and sell it all at $110 the same day
    useClock(SAME_DAY);
    logIn();
    deposit("1000.00");
    buy("AAPL", 1, "100.00");
    sell("AAPL", 1, "110.00");

    interactor.execute();

    // No holdings left, and no price needed: +$10 from the round trip
    PortfolioOutputData out = presenter.success;
    assertEquals(List.of(), out.holdings());
    assertEquals(Money.of("10.00"), out.todayChange());
  }

  @Test
  void execute_heldSinceYesterdayAndSoldEverythingToday_measuresTheSaleFromYesterdaysClose() {
    logIn();
    deposit("10000.00");
    buy("AAPL", 10, "100.00");
    buy("MSFT", 1, "300.00");
    tomorrow();
    sell("AAPL", 10, "104.00");
    prices.price("AAPL", "105.00", "100.00");
    prices.price("MSFT", "310.00", "300.00");

    interactor.execute();

    // AAPL: 10 sold at +$4 each over yesterday's close; MSFT, still held: +$10
    PortfolioOutputData out = presenter.success;
    assertEquals(1, out.holdings().size());
    assertEquals(Money.of("50.00"), out.todayChange());
  }

  @Test
  void execute_soldEverythingTodayAndPriceUnavailable_leavesItOut() {
    logIn();
    deposit("10000.00");
    buy("AAPL", 10, "100.00");
    tomorrow();
    sell("AAPL", 10, "104.00");

    interactor.execute();

    // Yesterday's close is unknown, so AAPL can't be measured; it isn't a holding, so it
    // isn't named as counted at cost either
    PortfolioOutputData out = presenter.success;
    assertEquals(Money.ZERO, out.todayChange());
    assertEquals(List.of(), out.unpricedTickers());
  }

  @Test
  void execute_asksOnlyForTradesSinceMidnightInTheMarketZone() {
    logIn();
    deposit("1000.00");

    interactor.execute();

    assertEquals("acc-1", dao.lastFilter.accountId());
    assertEquals(Instant.parse("2026-12-02T05:00:00Z"), dao.lastFilter.from());
    assertNull(dao.lastFilter.toExclusive());
    assertNull(dao.lastFilter.ticker());
  }

  // ---- Edge cases ----

  @Test
  void execute_noHoldings_showsCashOnly() {
    logIn();
    deposit("10000.00");

    interactor.execute();

    PortfolioOutputData out = presenter.success;
    assertTrue(out.holdings().isEmpty());
    assertEquals(Money.of("10000.00"), out.cash());
    assertEquals(Money.ZERO, out.stocksValue());
    assertEquals(Money.of("10000.00"), out.totalValue());
    assertEquals(new BigDecimal("0.00"), out.unrealizedPercent());
    assertEquals(Money.ZERO, out.allTimeGain());
    assertNull(presenter.failure);
  }

  @Test
  void execute_soldEverything_dropsTheHolding() {
    logIn();
    deposit("1000.00");
    buy("AAPL", 5, "100.00");
    sell("AAPL", 5, "110.00");

    interactor.execute();

    assertTrue(presenter.success.holdings().isEmpty());
    assertEquals(Money.of("1050.00"), presenter.success.cash());
    assertEquals(Money.of("50.00"), presenter.success.realizedGain());
  }

  @Test
  void execute_tickerNoLongerHeldWhenItsPositionIsRead_isSkipped() {
    // Inputs: the ticker list still names GONE, as when a sale lands between reading the
    // list and reading the position
    dao.account = Optional.of(new Account("acc-1", "u-1") {
      @Override
      public synchronized Map<String, Long> getAllPositions() {
        Map<String, Long> all = new HashMap<>(super.getAllPositions());
        all.put("GONE", 5L);
        return all;
      }
    });
    logIn();
    deposit("1000.00");
    buy("AAPL", 2, "100.00");
    prices.price("AAPL", "110.00", "100.00");

    // Action
    interactor.execute();

    // Assertion: only AAPL, and nothing asked about GONE
    PortfolioOutputData out = presenter.success;
    assertEquals(1, out.holdings().size());
    assertEquals("AAPL", out.holdings().get(0).ticker());
  }

  @Test
  void execute_priceUnavailable_countsThatHoldingAtCostAndNamesIt() {
    logIn();
    deposit("1000.00");
    buy("AAPL", 2, "100.00");
    buy("MSFT", 1, "300.00");
    prices.price("AAPL", "110.00", "100.00");

    interactor.execute();

    PortfolioOutputData out = presenter.success;
    PortfolioOutputData.Holding msft = out.holdings().get(1);
    assertFalse(msft.isPriced());
    assertNull(msft.price());
    assertNull(msft.unrealizedGain());
    assertNull(msft.returnPercent());
    assertNull(msft.todayChange());
    assertEquals(Money.of("300.00"), msft.marketValue());
    assertEquals(List.of("MSFT"), out.unpricedTickers());
    // AAPL's gain only; MSFT adds nothing
    assertEquals(Money.of("520.00"), out.stocksValue());
    assertEquals(Money.of("20.00"), out.unrealizedGain());
    assertEquals(Money.of("20.00"), out.todayChange());
    assertEquals(Money.of("1020.00"), out.totalValue());
  }

  @Test
  void execute_notLoggedIn_fails() {
    interactor.execute();

    assertEquals(PortfolioInteractor.NOT_LOGGED_IN, presenter.failure);
    assertNull(presenter.success);
  }

  @Test
  void execute_noAccount_fails() {
    logIn();
    dao.account = Optional.empty();

    interactor.execute();

    assertEquals(PortfolioInteractor.NO_ACCOUNT, presenter.failure);
    assertNull(presenter.success);
  }

  @Test
  void execute_loggedOutWhilePricesLoad_presentsNothing() {
    logIn();
    deposit("1000.00");
    buy("AAPL", 1, "100.00");
    prices.price("AAPL", "110.00", "100.00");
    prices.whileFetching = session::clear;

    interactor.execute();

    assertNull(presenter.success);
    assertNull(presenter.failure);
  }

  @Test
  void execute_otherUserLoggedInWhilePricesLoad_presentsNothing() {
    logIn();
    deposit("1000.00");
    buy("AAPL", 1, "100.00");
    prices.price("AAPL", "110.00", "100.00");
    prices.whileFetching = () -> session.start(
        new User("u-2", "bob", "hash"));

    interactor.execute();

    assertNull(presenter.success);
  }

  @Test
  void percentOf_wholeNotPositive_isZero() {
    assertEquals(new BigDecimal("0.00"),
        PortfolioInteractor.percentOf(Money.of("5.00"), Money.ZERO));
    assertEquals(new BigDecimal("0.00"),
        PortfolioInteractor.percentOf(Money.of("5.00"), Money.of("-1.00")));
  }

  @Test
  void constructor_nullArgument_throws() {
    assertThrows(NullPointerException.class,
        () -> new PortfolioInteractor(null, presenter, prices, session, NEXT_DAY));
    assertThrows(NullPointerException.class,
        () -> new PortfolioInteractor(dao, null, prices, session, NEXT_DAY));
    assertThrows(NullPointerException.class,
        () -> new PortfolioInteractor(dao, presenter, null, session, NEXT_DAY));
    assertThrows(NullPointerException.class,
        () -> new PortfolioInteractor(dao, presenter, prices, null, NEXT_DAY));
    assertThrows(NullPointerException.class,
        () -> new PortfolioInteractor(dao, presenter, prices, session, null));
  }

  // ---- Helpers ----

  private void useClock(Clock clock) {
    interactor = new PortfolioInteractor(dao, presenter, prices, session, clock);
  }

  /** Makes later trades happen on the day the interactor treats as today. */
  private void tomorrow() {
    tradeTime = NEXT_DAY.instant();
  }

  private void logIn() {
    session.start(new User("u-1", "alice", "hash"));
  }

  private void deposit(String amount) {
    dao.entries.add(
        JournalEntryFactory.forOpeningDeposit("e-dep", "acc-1", NOW, Money.of(amount)));
  }

  private void buy(String ticker, long quantity, String price) {
    Trade trade = trade(ticker, OrderSide.BUY, quantity, price);
    dao.account.orElseThrow().addPosition(trade);
    dao.trades.add(trade);
    dao.entries.add(
        JournalEntryFactory.forBuy("e-" + trade.id(), trade.soldAt(), trade, Money.ZERO));
  }

  private void sell(String ticker, long quantity, String price) {
    Trade trade = trade(ticker, OrderSide.SELL, quantity, price);
    Account account = dao.account.orElseThrow();
    Money costRemoved = account.getPosition(ticker).getTotalCost();
    account.popPosition(trade);
    dao.trades.add(trade);
    var left = account.getPosition(ticker);
    if (left != null) {
      costRemoved = costRemoved.subtract(left.getTotalCost());
    }
    dao.entries.add(
        JournalEntryFactory.forSell(
            "e-" + trade.id(), trade.soldAt(), trade, costRemoved, Money.ZERO));
  }

  private Trade trade(String ticker, OrderSide side, long quantity, String price) {
    return new Trade(
        ticker, side, quantity, Money.of(price), tradeTime, "acc-1", "t-" + nextId++);
  }

  private static void assertHolding(PortfolioOutputData.Holding holding, String marketValue,
      String gain, String percent, String today) {
    assertEquals(Money.of(marketValue), holding.marketValue(), holding.ticker());
    assertEquals(Money.of(gain), holding.unrealizedGain(), holding.ticker());
    assertEquals(new BigDecimal(percent), holding.returnPercent(), holding.ticker());
    assertEquals(Money.of(today), holding.todayChange(), holding.ticker());
  }
}
