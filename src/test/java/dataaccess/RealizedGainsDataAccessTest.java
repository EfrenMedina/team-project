package dataaccess;

import static org.junit.jupiter.api.Assertions.assertEquals;

import entity.Account;
import entity.JournalEntry;
import entity.JournalEntryFactory;
import entity.LedgerAccount;
import entity.LedgerBalance;
import entity.Money;
import entity.Order;
import entity.OrderSide;
import entity.Trade;
import entity.User;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import usecase.realizedgains.RealizedGainsDataAccessInterface;
import usecase.realizedgains.RealizedGainsInputData;
import usecase.realizedgains.RealizedGainsInteractor;
import usecase.realizedgains.RealizedGainsOutputBoundary;
import usecase.realizedgains.RealizedGainsOutputData;

/**
 * Runs the realized gains report on both real data stores, after saving buys and sells the
 * way the buy and sell use cases do. The times have nanoseconds, which SQLite keeps only to
 * the millisecond, so this also checks that each sale still finds its journal entry.
 */
class RealizedGainsDataAccessTest {

  private static final Instant BUY_TIME = Instant.parse("2026-11-02T14:30:00.123456789Z");
  private static final Instant SELL_1 = Instant.parse("2026-11-20T15:00:00.987654321Z");
  private static final Instant SELL_2 = Instant.parse("2026-12-03T16:45:10.000000500Z");

  @Test
  void inMemory_buyThenTwoSells_reportsBothSales() {
    InMemoryUserDataAccessObject dataAccess = new InMemoryUserDataAccessObject();
    dataAccess.saveNewUser(new User("user-1", "alice", "hash"), new Account("acc-1", "user-1"),
        JournalEntryFactory.forOpeningDeposit("entry-0", "acc-1", BUY_TIME,
            Money.of("100000.00")));

    checkReport(dataAccess, dataAccess::executeTrade);
  }

  @Test
  void sqlite_buyThenTwoSells_reportsBothSales() {
    try (SqliteDatabase database = SqliteDatabase.openInMemory()) {
      new SqliteUserDataAccessObject(database).saveNewUser(
          new User("user-1", "alice", "hash"), new Account("acc-1", "user-1"),
          JournalEntryFactory.forOpeningDeposit("entry-0", "acc-1", BUY_TIME,
              Money.of("100000.00")));
      SqliteTradingDataAccessObject dataAccess = new SqliteTradingDataAccessObject(database);

      checkReport(dataAccess, dataAccess::executeTrade);
    }
  }

  /** Saves one trade with its order and entry. */
  private interface Saver {
    void save(Order order, Trade trade, JournalEntry entry);
  }

  private static void checkReport(RealizedGainsDataAccessInterface dataAccess, Saver saver) {
    // Buy 10 at $100, sell 4 at $120 (gain $80), then sell 2 at $90 (loss $20).
    Trade buy = new Trade("AAPL", OrderSide.BUY, 10, Money.of("100.00"), BUY_TIME, "acc-1", "t1");
    saver.save(order("o1", OrderSide.BUY, 10), buy,
        JournalEntryFactory.forBuy("e1", BUY_TIME, buy, Money.ZERO));
    Trade sell1 = new Trade("AAPL", OrderSide.SELL, 4, Money.of("120.00"), SELL_1, "acc-1", "t2");
    saver.save(order("o2", OrderSide.SELL, 4), sell1,
        JournalEntryFactory.forSell("e2", SELL_1, sell1, Money.of("400.00"), Money.ZERO));
    Trade sell2 = new Trade("AAPL", OrderSide.SELL, 2, Money.of("90.00"), SELL_2, "acc-1", "t3");
    saver.save(order("o3", OrderSide.SELL, 2), sell2,
        JournalEntryFactory.forSell("e3", SELL_2, sell2, Money.of("200.00"), Money.ZERO));

    RealizedGainsOutputData[] result = new RealizedGainsOutputData[1];
    InMemorySessionHolder session = new InMemorySessionHolder();
    session.start(new User("user-1", "alice", "hash"));
    new RealizedGainsInteractor(dataAccess, new RealizedGainsOutputBoundary() {
      @Override
      public void prepareSuccessView(RealizedGainsOutputData outputData) {
        result[0] = outputData;
      }

      @Override
      public void prepareFailView(String message) {
        throw new AssertionError(message);
      }
    }, session).execute(RealizedGainsInputData.ALL_TIME);

    RealizedGainsOutputData out = result[0];
    assertEquals(2, out.sales().size());
    assertEquals(Money.of("-20.00"), out.sales().get(0).gain());
    assertEquals(Money.of("80.00"), out.sales().get(1).gain());
    assertEquals(Money.of("660.00"), out.totalProceeds());
    assertEquals(Money.of("600.00"), out.totalCostBasis());
    assertEquals(Money.of("60.00"), out.netGain());
    assertEquals(List.of(2026), out.years());
    // The report agrees with the ledger, as the Portfolio screen's Realized P/L reads it.
    assertEquals(LedgerBalance.balanceOf(LedgerAccount.REALIZED_GAINS,
        dataAccess.findJournalEntries("acc-1")), out.netGain());
  }

  private static Order order(String id, OrderSide side, long quantity) {
    Order order = new Order(id, "acc-1", "AAPL");
    order.setSide(side);
    order.setAmount(quantity);
    order.fillOrder();
    return order;
  }
}
