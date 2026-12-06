package interfaceadapter.realizedgains;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

/**
 * What the Realized gains screen shows. Money is in cents and percentages are already
 * multiplied by 100 (2.80 means 2.80%); the screen formats them with their + or − sign.
 *
 * @param loaded false until the first load finishes, so the screen shows dashes, not $0.00
 * @param year the year shown, or null for all time
 * @param years every year with a sale, newest first
 * @param rows one per sale, newest first
 * @param bySymbol the net gain of each ticker, largest first
 * @param totalProceedsCents what every sale shown was sold for
 * @param totalCostCents the cost basis of every sale shown
 * @param totalFeesCents the buy and sell commissions of every sale shown
 * @param netCents the net realized gain, after fees
 * @param returnPercent the net gain as a percentage of the total cost basis
 * @param gainsCents the gains of the sales that made money
 * @param gainCount how many sales made money
 * @param lossesCents the losses of the sales that lost money; zero or less
 * @param lossCount how many sales lost money
 * @param emptyMessage shown instead of the table when there are no sales, or null
 * @param error the message to show above the table, or {@code null} for none
 */
public record RealizedGainsState(
    boolean loaded,
    Integer year,
    List<Integer> years,
    List<Row> rows,
    List<Bar> bySymbol,
    long totalProceedsCents,
    long totalCostCents,
    long totalFeesCents,
    long netCents,
    BigDecimal returnPercent,
    long gainsCents,
    int gainCount,
    long lossesCents,
    int lossCount,
    String emptyMessage,
    String error) {

  /** Shown when the user has never sold anything. */
  public static final String NO_SALES = "You haven't sold any shares yet.";

  /** Nothing loaded and no error, as shown before the first load and after logout. */
  public static final RealizedGainsState EMPTY = new RealizedGainsState(
      false, null, List.of(), List.of(), List.of(), 0, 0, 0, 0, BigDecimal.ZERO,
      0, 0, 0, 0, NO_SALES, null);

  /**
   * Creates the state.
   *
   * @throws NullPointerException if any list or the return is null
   */
  public RealizedGainsState {
    years = List.copyOf(Objects.requireNonNull(years, "years"));
    rows = List.copyOf(Objects.requireNonNull(rows, "rows"));
    bySymbol = List.copyOf(Objects.requireNonNull(bySymbol, "bySymbol"));
    Objects.requireNonNull(returnPercent, "returnPercent");
  }

  /**
   * Returns this state with a different error, keeping everything else.
   *
   * @param message the new error, or {@code null} for none
   * @return the new state
   */
  public RealizedGainsState withError(String message) {
    return new RealizedGainsState(loaded, year, years, rows, bySymbol, totalProceedsCents,
        totalCostCents, totalFeesCents, netCents, returnPercent, gainsCents, gainCount,
        lossesCents, lossCount,
        emptyMessage, message);
  }

  /**
   * One sale on screen.
   *
   * @param date when it was sold, for example "Oct 24, 2026"
   * @param ticker the stock's ticker
   * @param quantity how many shares were sold
   * @param proceedsCents the price times the quantity, before the fee
   * @param costCents the cost basis of the shares sold
   * @param feesCents the sale's commission plus the buy commissions of the shares sold
   * @param gainCents proceeds minus cost basis minus fees
   * @param returnPercent the gain as a percentage of the cost basis
   */
  public record Row(
      String date,
      String ticker,
      long quantity,
      long proceedsCents,
      long costCents,
      long feesCents,
      long gainCents,
      BigDecimal returnPercent) {
  }

  /**
   * One bar of the "Realized gain by symbol" chart.
   *
   * @param ticker the stock's ticker
   * @param gainCents its net realized gain; negative for a net loss
   */
  public record Bar(String ticker, long gainCents) {
  }
}
