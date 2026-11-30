package dataaccess;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import entity.Account;
import entity.EntrySide;
import entity.JournalEntry;
import entity.JournalEntryFactory;
import entity.LedgerAccount;
import entity.LedgerLine;
import entity.Money;
import entity.Order;
import entity.Trade;
import entity.User;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import usecase.tradehistory.TradeHistoryFilter;

/**
 * Tests for the trade history use case's method on {@link InMemoryUserDataAccessObject}.
 * Trades are saved the way the buy use case saves them, through {@code executeTrade}.
 */
class InMemoryUserDataAccessObjectTradeHistoryTest {

  private static final Instant NOV_1 = Instant.parse("2026-11-01T10:00:00Z");
  private static final Instant NOV_2 = Instant.parse("2026-11-02T10:00:00Z");
  private static final Instant NOV_3 = Instant.parse("2026-11-03T10:00:00Z");

  private final InMemoryUserDataAccessObject dataAccess = new InMemoryUserDataAccessObject();

  @BeforeEach
  void setUp() {
    saveUser("user-1", "alice", "acc-1");
    saveUser("user-2", "bob", "acc-2");
  }

  @Test
  void findTrades_noTrades_returnsEmptyList() {
    // Action / Assertion
    assertTrue(dataAccess.findTrades(filter(null, null, null)).isEmpty());
  }

  @Test
  void findTrades_onlyOtherAccountsTrades_returnsNothing() {
    // Inputs
    buy("t1", "AAPL", NOV_1, "acc-2");

    // Action / Assertion
    assertTrue(dataAccess.findTrades(filter(null, null, null)).isEmpty());
  }

  @Test
  void findTrades_noFilters_returnsEveryTradeOfTheAccount() {
    // Inputs
    buy("t1", "AAPL", NOV_1, "acc-1");
    buy("t2", "MSFT", NOV_2, "acc-1");
    buy("t3", "MSFT", NOV_2, "acc-2");

    // Action
    List<Trade> found = dataAccess.findTrades(filter(null, null, null));

    // Assertion
    assertEquals(List.of("t1", "t2"), ids(found));
  }

  @Test
  void findTrades_tickerFilter_returnsOnlyThatTicker() {
    // Inputs
    buy("t1", "AAPL", NOV_1, "acc-1");
    buy("t2", "MSFT", NOV_2, "acc-1");

    // Action
    List<Trade> found = dataAccess.findTrades(filter("MSFT", null, null));

    // Assertion
    assertEquals(List.of("t2"), ids(found));
  }

  @Test
  void findTrades_dateBounds_includeFromAndExcludeToExclusive() {
    // Inputs
    buy("t1", "AAPL", NOV_1, "acc-1");
    buy("t2", "AAPL", NOV_2, "acc-1");
    buy("t3", "AAPL", NOV_3, "acc-1");

    // Action
    List<Trade> found = dataAccess.findTrades(filter(null, NOV_2, NOV_3));

    // Assertion
    assertEquals(List.of("t2"), ids(found));
  }

  @Test
  void findTrades_tradeWithNoTimeAndDateBound_isLeftOut() {
    // Inputs
    buy("t1", "AAPL", null, "acc-1");

    // Action / Assertion
    assertTrue(dataAccess.findTrades(filter(null, NOV_1, null)).isEmpty());
    assertTrue(dataAccess.findTrades(filter(null, null, NOV_3)).isEmpty());
    assertEquals(1, dataAccess.findTrades(filter(null, null, null)).size());
  }

  @Test
  void findTrades_changingReturnedList_leavesStoreAlone() {
    // Inputs
    buy("t1", "AAPL", NOV_1, "acc-1");
    List<Trade> found = dataAccess.findTrades(filter(null, null, null));

    // Action
    found.clear();

    // Assertion
    assertEquals(1, dataAccess.findTrades(filter(null, null, null)).size());
  }

  /** Saves a user with an account and a $100,000 opening deposit. */
  private void saveUser(String userId, String username, String accountId) {
    dataAccess.saveNewUser(
        new User(userId, username, "hash"),
        new Account(accountId, userId),
        JournalEntryFactory.forOpeningDeposit(
            "entry-" + accountId, accountId, NOV_1, Money.of("100000.00")));
  }

  /** Saves a filled buy of 10 shares at $1.00 the way the buy use case does. */
  private void buy(String tradeId, String ticker, Instant at, String accountId) {
    Trade trade = new Trade(ticker, 10, Money.of("1.00"), at, accountId, tradeId);
    Money cost = trade.total();
    JournalEntry entry = new JournalEntry(
        "entry-" + tradeId, accountId, "Buy 10 " + ticker, NOV_1, List.of(
            new LedgerLine(LedgerAccount.INVESTMENTS_AT_COST, EntrySide.DEBIT, cost),
            new LedgerLine(LedgerAccount.CASH, EntrySide.CREDIT, cost)));
    dataAccess.executeTrade(new Order("order-" + tradeId, accountId, ticker), trade, entry);
  }

  private static TradeHistoryFilter filter(String ticker, Instant from, Instant toExclusive) {
    return new TradeHistoryFilter("acc-1", ticker, from, toExclusive);
  }

  private static List<String> ids(List<Trade> trades) {
    return trades.stream().map(Trade::id).toList();
  }
}
