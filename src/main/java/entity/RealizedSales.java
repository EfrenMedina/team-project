package entity;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Works out each sale's realized gain after commissions, from an account's trades and journal
 * entries. The realized gains report, the Portfolio screen and the sell confirmation all use
 * it, so they always show the same number.
 *
 * <p>A sale's fees are its own commission plus its share of the buy commissions of the shares
 * sold: selling 4 of 10 shares takes 4/10 of what buying them cost in fees, like the average
 * cost of a position. Every commission is read from the Commission expense line of the
 * trade's journal entry, which is what the {@link CommissionPolicy} charged when the trade was
 * made, so nothing is hard-coded and a later change of fee doesn't rewrite past sales.
 *
 * <p>A trade's entry is the one saved with it: same account, same time and the description
 * {@link JournalEntryFactory#buyDescription} or {@link JournalEntryFactory#sellDescription}
 * gives it. A trade without one is left out.
 */
public final class RealizedSales {

  private RealizedSales() {
  }

  /**
   * One sale with its journal entry and fees.
   *
   * @param trade the sell trade
   * @param entry the sale's journal entry
   * @param fees the sale's commission plus the buy commissions of the shares sold
   */
  public record Sale(Trade trade, JournalEntry entry, Money fees) {

    /**
     * Returns what the shares sold cost, from the entry's Investments at cost credit.
     *
     * @return the cost basis of the shares sold
     */
    public Money costBasis() {
      // Investments at cost grows with a debit, so a sale's credit gives a negative balance.
      return Money.ZERO.subtract(
          LedgerBalance.balanceOf(LedgerAccount.INVESTMENTS_AT_COST, List.of(entry)));
    }

    /**
     * Returns the gain after fees: proceeds minus cost basis minus fees.
     *
     * @return the realized gain; negative for a loss
     */
    public Money gainAfterFees() {
      return LedgerBalance.balanceOf(LedgerAccount.REALIZED_GAINS, List.of(entry))
          .subtract(fees);
    }
  }

  /**
   * Returns every sale in the trades, oldest first, with its fees.
   *
   * @param trades the account's trades, in any order
   * @param entries the account's journal entries, in any order
   * @return the sales that have a journal entry, oldest first
   */
  public static List<Sale> of(List<Trade> trades, List<JournalEntry> entries) {
    Objects.requireNonNull(trades, "trades");
    Objects.requireNonNull(entries, "entries");
    List<Trade> ordered = new ArrayList<>();
    for (Trade trade : trades) {
      if (trade.soldAt() != null) {
        ordered.add(trade);
      }
    }
    ordered.sort(Comparator.comparing(Trade::soldAt));

    List<Sale> sales = new ArrayList<>();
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
      } else {
        Money fees = held.remove(trade.quantity()).add(commissionOf(entry));
        sales.add(new Sale(trade, entry, fees));
      }
    }
    return sales;
  }

  /**
   * Returns the realized gain of every sale after fees, added up.
   *
   * @param trades the account's trades, in any order
   * @param entries the account's journal entries, in any order
   * @return the net realized gain after commissions; negative for a net loss
   */
  public static Money netGain(List<Trade> trades, List<JournalEntry> entries) {
    Money net = Money.ZERO;
    for (Sale sale : of(trades, entries)) {
      net = net.add(sale.gainAfterFees());
    }
    return net;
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

  /** The commission an entry charged. */
  private static Money commissionOf(JournalEntry entry) {
    return LedgerBalance.balanceOf(LedgerAccount.COMMISSION_EXPENSE, List.of(entry));
  }

  /** The buy commissions of the shares of one ticker still held. */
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
}
