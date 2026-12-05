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
 * with its proceeds, cost basis, gain and return, the totals, and the net gain of each ticker.
 *
 * <p>Every number comes from what the sell use case saved. The proceeds are the sale trade's
 * price times its quantity. The cost basis and the gain are read from the sale's journal
 * entry (its Investments at cost credit and its Realized gains line), so the report always
 * agrees with the ledger and with the Realized P/L on the Portfolio screen. A sale's entry is
 * the one saved with it: same account, same time and the description
 * {@link JournalEntryFactory#sellDescription} gives it.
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

    // Pair each sale with its entry. Every year is kept, so the year list is complete.
    List<Trade> sales = new ArrayList<>();
    List<JournalEntry> saleEntries = new ArrayList<>();
    Set<String> usedEntries = new HashSet<>();
    for (Trade trade : trades) {
      if (trade.side() != OrderSide.SELL || trade.soldAt() == null) {
        continue;
      }
      JournalEntry entry = entryOf(trade, entries, usedEntries);
      if (entry != null) {
        usedEntries.add(entry.id());
        sales.add(trade);
        saleEntries.add(entry);
      }
    }

    Integer year = inputData.year();
    Set<Integer> years = new TreeSet<>(Comparator.reverseOrder());
    List<RealizedGainsOutputData.Sale> rows = new ArrayList<>();
    List<JournalEntry> shownEntries = new ArrayList<>();
    for (int i = 0; i < sales.size(); i++) {
      Trade trade = sales.get(i);
      int saleYear = yearOf(trade.soldAt());
      years.add(saleYear);
      if (year == null || year == saleYear) {
        rows.add(toSale(trade, saleEntries.get(i)));
        shownEntries.add(saleEntries.get(i));
      }
    }
    rows.sort(Comparator.comparing(RealizedGainsOutputData.Sale::soldAt).reversed());

    RealizedGainsOutputData output = summarize(year, rows, shownEntries, new ArrayList<>(years));

    // The user may have logged out (or someone else logged in) while the report was read in
    // the background. Showing it now would put the last user's sales on screen.
    if (!isStillLoggedIn(userId)) {
      return;
    }
    presenter.prepareSuccessView(output);
  }

  /** Finds the unused sale entry saved with a sell trade, or null if there is none. */
  private static JournalEntry entryOf(
      Trade trade, List<JournalEntry> entries, Set<String> usedEntries) {
    String description = JournalEntryFactory.sellDescription(trade);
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

  /** Builds one row from a sale and its journal entry. */
  private static RealizedGainsOutputData.Sale toSale(Trade trade, JournalEntry entry) {
    List<JournalEntry> one = List.of(entry);
    // Investments at cost grows with a debit, so a sale's credit gives a negative balance.
    Money costBasis =
        Money.ZERO.subtract(LedgerBalance.balanceOf(LedgerAccount.INVESTMENTS_AT_COST, one));
    Money gain = LedgerBalance.balanceOf(LedgerAccount.REALIZED_GAINS, one);
    return new RealizedGainsOutputData.Sale(
        trade.soldAt(), trade.ticker(), trade.quantity(), trade.total(), costBasis, gain,
        percentOf(gain, costBasis));
  }

  /** Adds up the rows shown into the totals, the gains and losses, and each ticker's net. */
  private static RealizedGainsOutputData summarize(Integer year,
      List<RealizedGainsOutputData.Sale> rows, List<JournalEntry> entries, List<Integer> years) {
    Money proceeds = Money.ZERO;
    Money cost = Money.ZERO;
    Money gains = Money.ZERO;
    Money losses = Money.ZERO;
    int gainCount = 0;
    int lossCount = 0;
    Map<String, Money> byTicker = new LinkedHashMap<>();
    for (RealizedGainsOutputData.Sale sale : rows) {
      proceeds = proceeds.add(sale.proceeds());
      cost = cost.add(sale.costBasis());
      if (sale.gain().isPositive()) {
        gains = gains.add(sale.gain());
        gainCount++;
      } else if (sale.gain().isNegative()) {
        losses = losses.add(sale.gain());
        lossCount++;
      }
      byTicker.merge(sale.ticker(), sale.gain(), Money::add);
    }
    Money net = LedgerBalance.balanceOf(LedgerAccount.REALIZED_GAINS, entries);

    List<RealizedGainsOutputData.SymbolGain> bySymbol = new ArrayList<>();
    byTicker.forEach((ticker, gain) ->
        bySymbol.add(new RealizedGainsOutputData.SymbolGain(ticker, gain)));
    bySymbol.sort(Comparator.comparing(RealizedGainsOutputData.SymbolGain::gain).reversed()
        .thenComparing(RealizedGainsOutputData.SymbolGain::ticker));

    return new RealizedGainsOutputData(year, rows, bySymbol, proceeds, cost, net,
        percentOf(net, cost), gains, gainCount, losses, lossCount, years);
  }

  private boolean isStillLoggedIn(String userId) {
    return sessionHolder.currentUser().map(User::id).filter(userId::equals).isPresent();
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
