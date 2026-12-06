package entity;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Standard recipes for journal entries, so nobody writes debits and credits by hand.
 *
 * <p>It has one recipe per event: the opening deposit (SCRUM-26 sign-up), the buy (SCRUM-33)
 * and the sell (SCRUM-34). Each one follows the table in {@code docs/ledger.md}.
 */
public final class JournalEntryFactory {

  private JournalEntryFactory() {
  }

  /**
   * Creates the entry for money put into an account: debit Cash, credit Contributed capital.
   *
   * @param entryId unique id of the new entry
   * @param accountId the trading account receiving the money
   * @param postedAt when the deposit happened
   * @param amount how much was deposited; must be greater than zero
   * @return a balanced two-line entry
   * @throws NullPointerException if any argument is null
   * @throws IllegalArgumentException if {@code amount} is not greater than zero
   */
  public static JournalEntry forOpeningDeposit(
      String entryId, String accountId, Instant postedAt, Money amount) {
    return new JournalEntry(entryId, accountId, "Opening deposit", postedAt, List.of(
        new LedgerLine(LedgerAccount.CASH, EntrySide.DEBIT, amount),
        new LedgerLine(LedgerAccount.CONTRIBUTED_CAPITAL, EntrySide.CREDIT, amount)));
  }

  /**
   * Creates the entry for a filled buy: debit Investments at cost for the shares, debit
   * Commission expense for the fee, and credit Cash for both together. With no commission the
   * Commission expense line is left out, because a ledger line can't be zero.
   *
   * <p>The account, the amount and the description all come from the trade, so the entry
   * can't disagree with it.
   *
   * @param entryId unique id of the new entry
   * @param postedAt when the buy happened
   * @param trade the trade that filled the buy order; its account is the entry's account
   * @param commission the fee charged for the trade; zero or more
   * @return a balanced entry with two lines, or three when there is a commission
   * @throws NullPointerException if any argument is null
   * @throws IllegalArgumentException if {@code trade} is a sell or {@code commission} is
   *     negative
   */
  public static JournalEntry forBuy(
      String entryId, Instant postedAt, Trade trade, Money commission) {
    Objects.requireNonNull(trade, "trade");
    Objects.requireNonNull(commission, "commission");
    if (trade.side() != OrderSide.BUY) {
      throw new IllegalArgumentException("Trade " + trade.id() + " is a sell, not a buy");
    }
    if (commission.isNegative()) {
      throw new IllegalArgumentException("Commission can't be negative: " + commission);
    }
    Money sharesCost = trade.total();
    List<LedgerLine> lines = new ArrayList<>();
    lines.add(new LedgerLine(LedgerAccount.INVESTMENTS_AT_COST, EntrySide.DEBIT, sharesCost));
    if (commission.isPositive()) {
      lines.add(new LedgerLine(LedgerAccount.COMMISSION_EXPENSE, EntrySide.DEBIT, commission));
    }
    lines.add(new LedgerLine(LedgerAccount.CASH, EntrySide.CREDIT, sharesCost.add(commission)));
    return new JournalEntry(entryId, trade.accountId(), buyDescription(trade), postedAt, lines);
  }

  /**
   * Creates the entry for a filled sell, following {@code docs/ledger.md}:
   *
   * <ul>
   *   <li>debit Cash for the proceeds minus the fee;
   *   <li>debit Commission expense for the fee;
   *   <li>credit Investments at cost for the cost of the shares sold;
   *   <li>credit Realized gains for a gain (proceeds above the cost), or debit it for a loss.
   * </ul>
   *
   * <p>The fee is recorded on its own and is not taken off the gain. A line that would be zero
   * is left out, because a ledger line can't be zero: no Commission line without a fee, and no
   * Realized gains line when the shares sold for exactly what they cost. In the unusual case
   * where the fee is larger than the proceeds, Cash is credited the difference instead. The
   * entry is always balanced.
   *
   * @param entryId unique id of the new entry
   * @param postedAt when the sell happened
   * @param trade the trade that filled the sell order; must be a sell; its account id is the
   *     account that sold, and its total is the proceeds
   * @param costRemoved the cost of the shares sold, from {@link Position#removeShares}; zero
   *     or more
   * @param commission the fee charged for the trade; zero or more
   * @return a balanced entry with two to four lines
   * @throws NullPointerException if any argument is null
   * @throws IllegalArgumentException if {@code trade} is a buy, or {@code costRemoved} or
   *     {@code commission} is negative
   */
  public static JournalEntry forSell(
      String entryId, Instant postedAt, Trade trade, Money costRemoved, Money commission) {
    Objects.requireNonNull(trade, "trade");
    Objects.requireNonNull(costRemoved, "costRemoved");
    Objects.requireNonNull(commission, "commission");
    if (trade.side() != OrderSide.SELL) {
      throw new IllegalArgumentException("Trade " + trade.id() + " is a buy, not a sell");
    }
    if (costRemoved.isNegative()) {
      throw new IllegalArgumentException("Cost removed can't be negative: " + costRemoved);
    }
    if (commission.isNegative()) {
      throw new IllegalArgumentException("Commission can't be negative: " + commission);
    }
    Money proceeds = trade.total();
    Money cashIn = proceeds.subtract(commission);
    Money gain = proceeds.subtract(costRemoved);

    List<LedgerLine> lines = new ArrayList<>();
    if (cashIn.isPositive()) {
      lines.add(new LedgerLine(LedgerAccount.CASH, EntrySide.DEBIT, cashIn));
    }
    if (commission.isPositive()) {
      lines.add(new LedgerLine(LedgerAccount.COMMISSION_EXPENSE, EntrySide.DEBIT, commission));
    }
    if (gain.isNegative()) {
      lines.add(new LedgerLine(
          LedgerAccount.REALIZED_GAINS, EntrySide.DEBIT, costRemoved.subtract(proceeds)));
    }
    if (costRemoved.isPositive()) {
      lines.add(new LedgerLine(LedgerAccount.INVESTMENTS_AT_COST, EntrySide.CREDIT, costRemoved));
    }
    if (gain.isPositive()) {
      lines.add(new LedgerLine(LedgerAccount.REALIZED_GAINS, EntrySide.CREDIT, gain));
    }
    if (cashIn.isNegative()) {
      lines.add(new LedgerLine(
          LedgerAccount.CASH, EntrySide.CREDIT, commission.subtract(proceeds)));
    }
    return new JournalEntry(entryId, trade.accountId(), sellDescription(trade), postedAt, lines);
  }

  /**
   * Returns the description {@link #forBuy} gives a purchase's entry, for example "Buy 5 AAPL".
   * The realized gains report uses it, with the time, to find the entry of each purchase.
   *
   * @param trade the purchase
   * @return the description of its journal entry
   */
  public static String buyDescription(Trade trade) {
    return "Buy " + trade.quantity() + " " + trade.ticker();
  }

  /**
   * Returns the description {@link #forSell} gives a sale's entry, for example "Sell 5 AAPL".
   * The realized gains report uses it, with the time, to find the entry of each sale.
   *
   * @param trade the sale
   * @return the description of its journal entry
   */
  public static String sellDescription(Trade trade) {
    return "Sell " + trade.quantity() + " " + trade.ticker();
  }
}
