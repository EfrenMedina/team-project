package dataaccess;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import entity.Account;
import entity.JournalEntryFactory;
import entity.Money;
import entity.Trade;
import entity.User;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import usecase.tradehistory.TradeHistoryFilter;

/** Tests for {@link InMemoryTradeDataAccessObject}. */
class InMemoryTradeDataAccessObjectTest {
  private static final Instant NOV_1 = Instant.parse("2026-11-01T10:00:00Z");
  private static final Instant NOV_2 = Instant.parse("2026-11-02T10:00:00Z");
  private static final Instant NOV_3 = Instant.parse("2026-11-03T10:00:00Z");

  private InMemoryUserDataAccessObject users;
  private InMemoryTradeDataAccessObject dao;

  @BeforeEach
  void setUp() {
    users = new InMemoryUserDataAccessObject();
    dao = new InMemoryTradeDataAccessObject(users);
  }

  private static Trade trade(String id, String ticker, Instant at, String account) {
    return new Trade(ticker, 10, Money.ofCents(100), at, account, id);
  }

  private static TradeHistoryFilter filter(String ticker, Instant from, Instant toExclusive) {
    return new TradeHistoryFilter("acc-1", ticker, from, toExclusive);
  }

  @Test
  void findTrades_onlyOtherAccountsTrades_returnsNothing() {
    dao.save(trade("t1", "AAPL", NOV_1, "acc-2"));

    assertTrue(dao.findTrades(filter(null, null, null)).isEmpty());
  }

  @Test
  void findTrades_noFilters_returnsEveryTradeOfTheAccount() {
    dao.save(trade("t1", "AAPL", NOV_1, "acc-1"));
    dao.save(trade("t2", "MSFT", NOV_2, "acc-1"));
    dao.save(trade("t3", "MSFT", NOV_2, "acc-2"));

    assertEquals(2, dao.findTrades(filter(null, null, null)).size());
  }

  @Test
  void findTrades_tickerFilter_returnsOnlyThatTicker() {
    dao.save(trade("t1", "AAPL", NOV_1, "acc-1"));
    dao.save(trade("t2", "MSFT", NOV_2, "acc-1"));

    List<Trade> found = dao.findTrades(filter("MSFT", null, null));

    assertEquals(1, found.size());
    assertEquals("t2", found.get(0).id());
  }

  @Test
  void findTrades_dateBounds_includeFromAndExcludeToExclusive() {
    dao.save(trade("t1", "AAPL", NOV_1, "acc-1"));
    dao.save(trade("t2", "AAPL", NOV_2, "acc-1"));
    dao.save(trade("t3", "AAPL", NOV_3, "acc-1"));

    List<Trade> found = dao.findTrades(filter(null, NOV_2, NOV_3));

    assertEquals(1, found.size());
    assertEquals("t2", found.get(0).id());
  }

  @Test
  void findTrades_tradeWithNoTimeAndDateBound_isLeftOut() {
    dao.save(trade("t1", "AAPL", null, "acc-1"));

    assertTrue(dao.findTrades(filter(null, NOV_1, null)).isEmpty());
    assertEquals(1, dao.findTrades(filter(null, null, null)).size());
  }

  @Test
  void findAccountIdByUserId_savedUser_returnsTheirAccountId() {
    User user = new User("u-1", "alice", "hash");
    Account account = new Account("acc-1", "u-1");
    users.saveNewUser(user, account, JournalEntryFactory.forOpeningDeposit(
        "e-1", "acc-1", NOV_1, Money.ofCents(10_000_000)));

    assertEquals(Optional.of("acc-1"), dao.findAccountIdByUserId("u-1"));
  }

  @Test
  void findAccountIdByUserId_unknownUser_returnsEmpty() {
    assertEquals(Optional.empty(), dao.findAccountIdByUserId("nobody"));
  }
}
