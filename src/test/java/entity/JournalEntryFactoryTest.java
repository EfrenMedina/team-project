package entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class JournalEntryFactoryTest {

  private static final Instant NOW = Instant.parse("2026-11-17T14:30:00Z");

  @Test
  void forOpeningDeposit_hundredThousand_putsItInCashAndContributedCapital() {
    // Inputs
    Money amount = Money.of("100000.00");

    // Action
    JournalEntry entry = JournalEntryFactory.forOpeningDeposit("entry-1", "acc-1", NOW, amount);

    // Assertion
    assertEquals("entry-1", entry.id());
    assertEquals("acc-1", entry.accountId());
    assertEquals(NOW, entry.postedAt());
    List<JournalEntry> entries = List.of(entry);
    assertEquals(amount, LedgerBalance.balanceOf(LedgerAccount.CASH, entries));
    assertEquals(amount, LedgerBalance.balanceOf(LedgerAccount.CONTRIBUTED_CAPITAL, entries));
  }

  @Test
  void forOpeningDeposit_zeroAmount_throws() {
    // Action / Assertion
    assertThrows(IllegalArgumentException.class,
        () -> JournalEntryFactory.forOpeningDeposit("entry-1", "acc-1", NOW, Money.ZERO));
  }

  @Test
  void forBuy_withCommission_matchesTheLedgerDocExample() {
    // Inputs: docs/ledger.md, "Buy 10 AAPL at $150 with a $1 fee"
    Trade trade = new Trade("AAPL", OrderSide.BUY, 10, Money.of("150.00"), NOW, "acc-1", "trade-1");

    // Action
    JournalEntry entry = JournalEntryFactory.forBuy("entry-1", NOW, trade, Money.of("1.00"));

    // Assertion
    assertEquals(List.of(
        new LedgerLine(LedgerAccount.INVESTMENTS_AT_COST, EntrySide.DEBIT, Money.of("1500.00")),
        new LedgerLine(LedgerAccount.COMMISSION_EXPENSE, EntrySide.DEBIT, Money.of("1.00")),
        new LedgerLine(LedgerAccount.CASH, EntrySide.CREDIT, Money.of("1501.00"))),
        entry.lines());
  }

  @Test
  void forBuy_sellTrade_throws() {
    // Inputs
    Trade sell = new Trade(
        "AAPL", OrderSide.SELL, 10, Money.of("190.00"), NOW, "acc-1", "trade-1");

    // Action / Assertion
    assertThrows(IllegalArgumentException.class,
        () -> JournalEntryFactory.forBuy("entry-1", NOW, sell, Money.ZERO));
  }

  @Test
  void forBuy_zeroCommission_leavesOutTheCommissionLine() {
    // Inputs
    Trade trade = new Trade("AAPL", OrderSide.BUY, 10, Money.of("190.00"), NOW, "acc-1", "trade-1");

    // Action
    JournalEntry entry = JournalEntryFactory.forBuy("entry-1", NOW, trade, Money.ZERO);

    // Assertion
    assertEquals(List.of(
        new LedgerLine(LedgerAccount.INVESTMENTS_AT_COST, EntrySide.DEBIT, Money.of("1900.00")),
        new LedgerLine(LedgerAccount.CASH, EntrySide.CREDIT, Money.of("1900.00"))),
        entry.lines());
  }

  @Test
  void forBuy_trade_takesAccountAndDescriptionFromIt() {
    // Inputs
    Trade trade = new Trade("AAPL", OrderSide.BUY, 10, Money.of("190.00"), NOW, "acc-1", "trade-1");

    // Action
    JournalEntry entry = JournalEntryFactory.forBuy("entry-1", NOW, trade, Money.ZERO);

    // Assertion
    assertEquals("entry-1", entry.id());
    assertEquals("acc-1", entry.accountId());
    assertEquals("Buy 10 AAPL", entry.description());
    assertEquals(NOW, entry.postedAt());
  }

  @Test
  void forBuy_afterDeposit_cashDropsByCostPlusCommission() {
    // Inputs
    JournalEntry deposit =
        JournalEntryFactory.forOpeningDeposit("entry-0", "acc-1", NOW, Money.of("10000.00"));
    Trade trade = new Trade("AAPL", OrderSide.BUY, 10, Money.of("150.00"), NOW, "acc-1", "trade-1");

    // Action
    JournalEntry buy = JournalEntryFactory.forBuy("entry-1", NOW, trade, Money.of("1.00"));

    // Assertion: the ledger doc's worked example, $10,000 - $1,501
    List<JournalEntry> entries = List.of(deposit, buy);
    assertEquals(Money.of("8499.00"), LedgerBalance.balanceOf(LedgerAccount.CASH, entries));
    assertEquals(Money.of("1500.00"),
        LedgerBalance.balanceOf(LedgerAccount.INVESTMENTS_AT_COST, entries));
  }

  @Test
  void forBuy_negativeCommission_throws() {
    // Inputs
    Trade trade = new Trade("AAPL", OrderSide.BUY, 10, Money.of("190.00"), NOW, "acc-1", "trade-1");

    // Action / Assertion
    assertThrows(IllegalArgumentException.class,
        () -> JournalEntryFactory.forBuy("entry-1", NOW, trade, Money.of("-1.00")));
  }

  @Test
  void forBuy_nullTrade_throws() {
    // Action / Assertion
    assertThrows(NullPointerException.class,
        () -> JournalEntryFactory.forBuy("entry-1", NOW, null, Money.ZERO));
  }

  // ---- forSell (SCRUM-34) ----

  @Test
  void forSell_buyTrade_throws() {
    // Inputs
    Trade buy = new Trade("AAPL", OrderSide.BUY, 5, Money.of("170.00"), NOW, "acc-1", "trade-2");

    // Action / Assertion
    assertThrows(IllegalArgumentException.class,
        () -> JournalEntryFactory.forSell(
            "entry-2", NOW, buy, Money.of("750.00"), Money.ZERO));
  }

  @Test
  void forSell_ledgerDocExample_reproducesItExactly() {
    // Inputs: docs/ledger.md. Deposit $10,000, buy 10 AAPL at $150 with a $1 fee, then
    // sell 5 AAPL at $170 with a $1 fee.
    final JournalEntry deposit = JournalEntryFactory.forOpeningDeposit(
        "entry-0", "acc-1", NOW, Money.of("10000.00"));
    Trade buyTrade =
        new Trade("AAPL", OrderSide.BUY, 10, Money.of("150.00"), NOW, "acc-1", "trade-1");
    final JournalEntry buy =
        JournalEntryFactory.forBuy("entry-1", NOW, buyTrade, Money.of("1.00"));
    Position position = new Position("AAPL", 10, buyTrade.total());
    Money costRemoved = position.removeShares(5);
    Trade sellTrade =
        new Trade("AAPL", OrderSide.SELL, 5, Money.of("170.00"), NOW, "acc-1", "trade-2");

    // Action
    JournalEntry sell = JournalEntryFactory.forSell(
        "entry-2", NOW, sellTrade, costRemoved, Money.of("1.00"));

    // Assertion: the entry's lines, as in the doc's table
    assertEquals(Money.of("750.00"), costRemoved);
    assertEquals(List.of(
        new LedgerLine(LedgerAccount.CASH, EntrySide.DEBIT, Money.of("849.00")),
        new LedgerLine(LedgerAccount.COMMISSION_EXPENSE, EntrySide.DEBIT, Money.of("1.00")),
        new LedgerLine(LedgerAccount.INVESTMENTS_AT_COST, EntrySide.CREDIT, Money.of("750.00")),
        new LedgerLine(LedgerAccount.REALIZED_GAINS, EntrySide.CREDIT, Money.of("100.00"))),
        sell.lines());
    assertEquals("acc-1", sell.accountId());
    assertEquals("Sell 5 AAPL", sell.description());

    // Assertion: the doc's "Balances after all three entries"
    List<JournalEntry> all = List.of(deposit, buy, sell);
    assertEquals(Money.of("9348.00"), LedgerBalance.balanceOf(LedgerAccount.CASH, all));
    assertEquals(Money.of("750.00"),
        LedgerBalance.balanceOf(LedgerAccount.INVESTMENTS_AT_COST, all));
    assertEquals(Money.of("2.00"),
        LedgerBalance.balanceOf(LedgerAccount.COMMISSION_EXPENSE, all));
    assertEquals(Money.of("10000.00"),
        LedgerBalance.balanceOf(LedgerAccount.CONTRIBUTED_CAPITAL, all));
    assertEquals(Money.of("100.00"), LedgerBalance.balanceOf(LedgerAccount.REALIZED_GAINS, all));
  }

  @Test
  void forSell_loss_debitsRealizedGains() {
    // Inputs: docs/ledger.md, the same 5 shares sold at $140 instead
    Trade trade = new Trade("AAPL", OrderSide.SELL, 5, Money.of("140.00"), NOW, "acc-1", "trade-2");

    // Action
    JournalEntry entry = JournalEntryFactory.forSell(
        "entry-2", NOW, trade, Money.of("750.00"), Money.of("1.00"));

    // Assertion
    assertEquals(List.of(
        new LedgerLine(LedgerAccount.CASH, EntrySide.DEBIT, Money.of("699.00")),
        new LedgerLine(LedgerAccount.COMMISSION_EXPENSE, EntrySide.DEBIT, Money.of("1.00")),
        new LedgerLine(LedgerAccount.REALIZED_GAINS, EntrySide.DEBIT, Money.of("50.00")),
        new LedgerLine(LedgerAccount.INVESTMENTS_AT_COST, EntrySide.CREDIT, Money.of("750.00"))),
        entry.lines());
    assertEquals(Money.of("-50.00"),
        LedgerBalance.balanceOf(LedgerAccount.REALIZED_GAINS, List.of(entry)));
  }

  @Test
  void forSell_gainWithNoCommission_hasThreeLines() {
    // Inputs
    Trade trade = new Trade("AAPL", OrderSide.SELL, 5, Money.of("170.00"), NOW, "acc-1", "trade-2");

    // Action
    JournalEntry entry = JournalEntryFactory.forSell(
        "entry-2", NOW, trade, Money.of("750.00"), Money.ZERO);

    // Assertion
    assertEquals(List.of(
        new LedgerLine(LedgerAccount.CASH, EntrySide.DEBIT, Money.of("850.00")),
        new LedgerLine(LedgerAccount.INVESTMENTS_AT_COST, EntrySide.CREDIT, Money.of("750.00")),
        new LedgerLine(LedgerAccount.REALIZED_GAINS, EntrySide.CREDIT, Money.of("100.00"))),
        entry.lines());
  }

  @Test
  void forSell_atCost_leavesOutRealizedGains() {
    // Inputs
    Trade trade = new Trade("AAPL", OrderSide.SELL, 5, Money.of("150.00"), NOW, "acc-1", "trade-2");

    // Action
    JournalEntry entry = JournalEntryFactory.forSell(
        "entry-2", NOW, trade, Money.of("750.00"), Money.ZERO);

    // Assertion
    assertEquals(List.of(
        new LedgerLine(LedgerAccount.CASH, EntrySide.DEBIT, Money.of("750.00")),
        new LedgerLine(LedgerAccount.INVESTMENTS_AT_COST, EntrySide.CREDIT, Money.of("750.00"))),
        entry.lines());
  }

  @Test
  void forSell_manyCombinations_isAlwaysBalanced() {
    // Inputs: gains, losses, break-even, with and without a fee, and a fee above the proceeds
    List<String> prices = List.of("0.01", "1.00", "99.99", "150.00", "150.01", "1000.00");
    List<String> costs = List.of("0.00", "0.01", "750.00", "5000.00");
    List<String> fees = List.of("0.00", "0.01", "1.00", "9.99", "10000.00");

    for (String price : prices) {
      for (String cost : costs) {
        for (String fee : fees) {
          Trade trade =
              new Trade("AAPL", OrderSide.SELL, 5, Money.of(price), NOW, "acc-1", "trade-1");

          // Action: the JournalEntry constructor refuses an unbalanced entry
          JournalEntry entry = JournalEntryFactory.forSell(
              "entry-1", NOW, trade, Money.of(cost), Money.of(fee));

          // Assertion
          Money debits = Money.ZERO;
          Money credits = Money.ZERO;
          for (LedgerLine line : entry.lines()) {
            if (line.side() == EntrySide.DEBIT) {
              debits = debits.add(line.amount());
            } else {
              credits = credits.add(line.amount());
            }
          }
          String label = price + " " + cost + " " + fee;
          assertEquals(debits, credits, label);
          // Cash goes up by the proceeds less the fee; gains are proceeds less cost
          List<JournalEntry> one = List.of(entry);
          assertEquals(trade.total().subtract(Money.of(fee)),
              LedgerBalance.balanceOf(LedgerAccount.CASH, one), label);
          assertEquals(trade.total().subtract(Money.of(cost)),
              LedgerBalance.balanceOf(LedgerAccount.REALIZED_GAINS, one), label);
        }
      }
    }
  }

  @Test
  void forSell_negativeCostOrCommission_throws() {
    // Inputs
    Trade trade = new Trade("AAPL", OrderSide.SELL, 5, Money.of("170.00"), NOW, "acc-1", "trade-2");

    // Action / Assertion
    assertThrows(IllegalArgumentException.class, () -> JournalEntryFactory.forSell(
        "entry-2", NOW, trade, Money.of("-1.00"), Money.ZERO));
    assertThrows(IllegalArgumentException.class, () -> JournalEntryFactory.forSell(
        "entry-2", NOW, trade, Money.of("750.00"), Money.of("-1.00")));
  }

  @Test
  void sellDescription_matchesTheSellEntrysDescription() {
    Trade sale = new Trade("AAPL", OrderSide.SELL, 5, Money.of("170.00"), NOW, "acc-1", "t-9");

    JournalEntry entry =
        JournalEntryFactory.forSell("e-9", NOW, sale, Money.of("750.00"), Money.ZERO);

    assertEquals("Sell 5 AAPL", JournalEntryFactory.sellDescription(sale));
    assertEquals(entry.description(), JournalEntryFactory.sellDescription(sale));
  }

  @Test
  void buyDescription_matchesTheBuyEntrysDescription() {
    Trade buy = new Trade("AAPL", OrderSide.BUY, 5, Money.of("170.00"), NOW, "acc-1", "t-8");

    JournalEntry entry = JournalEntryFactory.forBuy("e-8", NOW, buy, Money.ZERO);

    assertEquals("Buy 5 AAPL", JournalEntryFactory.buyDescription(buy));
    assertEquals(entry.description(), JournalEntryFactory.buyDescription(buy));
  }
}
