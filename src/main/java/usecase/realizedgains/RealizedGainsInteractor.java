package usecase.realizedgains;

import entity.Account;
import entity.JournalEntry;
import entity.JournalEntryFactory;
import entity.LedgerAccount;
import entity.LedgerBalance;
import entity.Money;
import entity.OrderSide;
import entity.Trade;
import entity.User;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import usecase.shared.SessionHolder;
import usecase.tradehistory.TradeHistoryFilter;

/**
 * Shows the logged-in user the gains and losses they locked in by selling: one row per sale
 * with its proceeds, cost basis, fees, gain and return, the totals, and the net gain of each
 * ticker.
 *
 * <p>Every number comes from what the buy and sell use cases saved. The proceeds are the sale
 * trade's price times its quantity. The cost basis is read from the sale's journal entry (its
 * Investments at cost credit). The fees are the commissions actually charged, read from the
 * Commission expense lines of the entries: the sale's own, plus the buy commissions of the
 * shares sold (a sale of half the shares takes half of them, like the average cost). The
 * commission policy decided those amounts when each trade was made, so nothing is hard-coded
 * here and a later change of fee doesn't rewrite past sales. The gain is after both fees, so
 * buying and selling at the same price shows a loss of the two commissions. A trade's entry is
 * the one saved with it: same account, same time and the description
 * {@link JournalEntryFactory#buyDescription} or {@link JournalEntryFactory#sellDescription}
 * gives it.
 *
 * <p>Years are calendar years in UTC, the time zone trade history shows.
 */
public class RealizedGainsInteractor implements RealizedGainsInputBoundary {

  /** Shown when nobody is logged in. */
  public static final String NOT_LOGGED_IN = "Please log in to see your realized gains.";

  /** Shown when the logged-in user has no trading account. */
  public static final String NO_ACCOUNT = "No account was found for this user.";

  private final RealizedGainsDataAccessInterface dataAccess;
  private final RealizedGainsOutputBoundary presenter;
  private final SessionHolder sessionHolder;

  /**
   * Creates the interactor.
   *
   * @param dataAccess where the account, its trades and its journal entries are read from
   * @param presenter where the result is sent
   * @param sessionHolder tells whose report to show
   * @throws NullPointerException if any argument is null
   */
  public RealizedGainsInteractor(
      RealizedGainsDataAccessInterface dataAccess,
      RealizedGainsOutputBoundary presenter,
      SessionHolder sessionHolder) {
    this.dataAccess = Objects.requireNonNull(dataAccess, "dataAccess");
    this.presenter = Objects.requireNonNull(presenter, "presenter");
    this.sessionHolder = Objects.requireNonNull(sessionHolder, "sessionHolder");
  }

  @Override
  public void execute(RealizedGainsInputData inputData) {
    Objects.requireNonNull(inputData, "inputData");
    Optional<User> user = sessionHolder.currentUser();
    if (user.isEmpty()) {
      presenter.prepareFailView(NOT_LOGGED_IN);
      return;
    }
    String userId = user.get().id();
    Optional<Account> account = dataAccess.findAccountByUserId(userId);
    if (account.isEmpty()) {
      presenter.prepareFailView(NO_ACCOUNT);
      return;
    }
    String accountId = account.get().getId();

    List<Trade> trades = dataAccess.findTrades(new TradeHistoryFilter(accountId, null, null, null));
    List<JournalEntry> entries = dataAccess.findJournalEntries(accountId);

    // Replay the trades oldest first, so each sale knows the buy fees of the shares it sold.
    // Every year is kept, so the year list is complete.
    List<Trade> ordered = new ArrayList<>();
    for (Trade trade : trades) {
      if (trade.soldAt() != null) {
        ordered.add(trade);
      }
    }
    ordered.sort(Comparator.comparing(Trade::soldAt));

    Integer year = inputData.year();
    Set<Integer> years = new TreeSet<>(Comparator.reverseOrder());
    List<RealizedGainsOutputData.Sale> rows = new ArrayList<>();
    Set<String> usedEntries = new HashSet<>();
    Map<String, BuyFees> buyFees = new HashMap<>();
    for (Trade trade : ordered) {
      JournalEntry entry = entryOf(trade, entries, usedEntries);
      if (entry == null) {
        continue;
      }
      usedEntries.add(entry.id());
      BuyFees held = buyFees.computeIfAbsent(trade.ticker(), t -> new BuyFees());
      if (trade.side() == OrderSide.BUY) {
        held.add(trade.quantity(), commissionOf(entry));
        continue;
      }
      Money buyFee = held.remove(trade.quantity());
      int saleYear = yearOf(trade.soldAt());
      years.add(saleYear);
      if (year == null || year == saleYear) {
        rows.add(toSale(trade, entry, buyFee));
      }
    }
    rows.sort(Comparator.comparing(RealizedGainsOutputData.Sale::soldAt).reversed());

    RealizedGainsOutputData output = summarize(year, rows, new ArrayList<>(years));

    // The user may have logged out (or someone else logged in) while the report was read in
    // the background. Showing it now would put the last user's sales on screen.
    if (!sessionHolder.isCurrentUser(userId)) {
      return;
    }
    presenter.prepareSuccessView(output);
  }

  /**
   * The buy commissions of the shares of one ticker still held. A sale takes the same share
   * of them as of the shares, like the average cost of a position.
   */
  private static final class BuyFees {
    private long shares;
    private long feeCents;

    void add(long quantity, Money fee) {
      shares += quantity;
      feeCents += fee.toCents();
    }

    /** Takes off the fees of {@code quantity} shares and returns them. */
    Money remove(long quantity) {
      long taken;
      if (shares <= 0) {
        taken = 0;
      } else if (quantity >= shares) {
        taken = feeCents;
      } else {
        taken = BigDecimal.valueOf(feeCents)
            .multiply(BigDecimal.valueOf(quantity))
            .divide(BigDecimal.valueOf(shares), 0, RoundingMode.HALF_EVEN)
            .longValueExact();
      }
      shares = Math.max(0, shares - quantity);
      feeCents -= taken;
      return Money.ofCents(taken);
    }
  }

  /** Finds the unused entry saved with a trade, or null if there is none. */
  private static JournalEntry entryOf(
      Trade trade, List<JournalEntry> entries, Set<String> usedEntries) {
    String description = trade.side() == OrderSide.SELL
        ? JournalEntryFactory.sellDescription(trade)
        : JournalEntryFactory.buyDescription(trade);
    for (JournalEntry entry : entries) {
      if (!usedEntries.contains(entry.id())
          && entry.postedAt().equals(trade.soldAt())
          && entry.description().equals(description)
          && entry.accountId().equals(trade.accountId())) {
        return entry;
      }
    }
    return null;
  }

  /** The commission an entry charged, as the commission policy worked it out at the time. */
  private static Money commissionOf(JournalEntry entry) {
    return LedgerBalance.balanceOf(LedgerAccount.COMMISSION_EXPENSE, List.of(entry));
  }

  /**
   * Builds one row from a sale, its journal entry and the buy fees of the shares sold. The
   * gain is after both fees: proceeds minus cost basis minus the buy and sell commissions.
   */
  private static RealizedGainsOutputData.Sale toSale(
      Trade trade, JournalEntry entry, Money buyFee) {
    List<JournalEntry> one = List.of(entry);
    // Investments at cost grows with a debit, so a sale's credit gives a negative balance.
    Money costBasis =
        Money.ZERO.subtract(LedgerBalance.balanceOf(LedgerAccount.INVESTMENTS_AT_COST, one));
    Money fees = buyFee.add(commissionOf(entry));
    Money gain = LedgerBalance.balanceOf(LedgerAccount.REALIZED_GAINS, one).subtract(fees);
    return new RealizedGainsOutputData.Sale(
        trade.soldAt(), trade.ticker(), trade.quantity(), trade.total(), costBasis, fees, gain,
        percentOf(gain, costBasis));
  }

  /** Adds up the rows shown into the totals, the gains and losses, and each ticker's net. */
  private static RealizedGainsOutputData summarize(Integer year,
      List<RealizedGainsOutputData.Sale> rows, List<Integer> years) {
    Money proceeds = Money.ZERO;
    Money cost = Money.ZERO;
    Money fees = Money.ZERO;
    Money net = Money.ZERO;
    Money gains = Money.ZERO;
    Money losses = Money.ZERO;
    int gainCount = 0;
    int lossCount = 0;
    Map<String, Money> byTicker = new LinkedHashMap<>();
    for (RealizedGainsOutputData.Sale sale : rows) {
      proceeds = proceeds.add(sale.proceeds());
      cost = cost.add(sale.costBasis());
      fees = fees.add(sale.fees());
      net = net.add(sale.gain());
      if (sale.gain().isPositive()) {
        gains = gains.add(sale.gain());
        gainCount++;
      } else if (sale.gain().isNegative()) {
        losses = losses.add(sale.gain());
        lossCount++;
      }
      byTicker.merge(sale.ticker(), sale.gain(), Money::add);
    }

    List<RealizedGainsOutputData.SymbolGain> bySymbol = new ArrayList<>();
    byTicker.forEach((ticker, gain) ->
        bySymbol.add(new RealizedGainsOutputData.SymbolGain(ticker, gain)));
    bySymbol.sort(Comparator.comparing(RealizedGainsOutputData.SymbolGain::gain).reversed()
        .thenComparing(RealizedGainsOutputData.SymbolGain::ticker));

    return new RealizedGainsOutputData(year, rows, bySymbol, proceeds, cost, fees, net,
        percentOf(net, cost), gains, gainCount, losses, lossCount, years);
  }

  private static int yearOf(Instant instant) {
    return instant.atZone(ZoneOffset.UTC).getYear();
  }

  /**
   * Returns {@code part} as a percentage of {@code whole}, rounded to two decimal places, for
   * example 2.80 for 2.80%. Returns 0 when {@code whole} is not above zero.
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
