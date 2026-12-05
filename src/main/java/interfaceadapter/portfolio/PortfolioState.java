package interfaceadapter.portfolio;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

/**
 * What the Portfolio screen shows. Money is in cents and percentages are already multiplied
 * by 100 (1.09 means 1.09%); the screen formats them with their + or − sign.
 *
 * @param loaded false until the first load finishes, so the screen shows dashes, not $0.00
 * @param rows one per holding, sorted by ticker
 * @param cashCents the cash in the account
 * @param stocksCents the market value of every holding
 * @param unrealizedCents the unrealized profit or loss of every holding
 * @param unrealizedPercent the unrealized profit or loss as a percentage of what was paid
 * @param todayCents how much the holdings moved today
 * @param todayPercent today's move as a percentage of yesterday's total value
 * @param totalValueCents cash plus the market value of the holdings
 * @param allTimeCents total value minus the money deposited
 * @param allTimePercent the all-time gain as a percentage of the money deposited
 * @param realizedCents the profit or loss already locked in by selling
 * @param error the message to show above the table, or {@code null} for none
 * @param notice a note about prices that couldn't be fetched, or {@code null} for none
 */
public record PortfolioState(
    boolean loaded,
    List<Row> rows,
    long cashCents,
    long stocksCents,
    long unrealizedCents,
    BigDecimal unrealizedPercent,
    long todayCents,
    BigDecimal todayPercent,
    long totalValueCents,
    long allTimeCents,
    BigDecimal allTimePercent,
    long realizedCents,
    String error,
    String notice) {

  /** Shown instead of the table when the user holds no stocks. */
  public static final String NO_HOLDINGS = "You don't own any stocks yet.";

  /** Nothing loaded and no error, as shown before the first load and after logout. */
  public static final PortfolioState EMPTY = new PortfolioState(
      false, List.of(), 0, 0, 0, BigDecimal.ZERO, 0, BigDecimal.ZERO, 0, 0, BigDecimal.ZERO,
      0, null, null);

  /**
   * Creates the state.
   *
   * @throws NullPointerException if {@code rows} or any percentage is null
   */
  public PortfolioState {
    rows = List.copyOf(Objects.requireNonNull(rows, "rows"));
    Objects.requireNonNull(unrealizedPercent, "unrealizedPercent");
    Objects.requireNonNull(todayPercent, "todayPercent");
    Objects.requireNonNull(allTimePercent, "allTimePercent");
  }

  /**
   * Returns this state with a different error, keeping everything else.
   *
   * @param message the new error, or {@code null} for none
   * @return the new state
   */
  public PortfolioState withError(String message) {
    return new PortfolioState(loaded, rows, cashCents, stocksCents, unrealizedCents,
        unrealizedPercent, todayCents, todayPercent, totalValueCents, allTimeCents,
        allTimePercent, realizedCents, message, notice);
  }

  /**
   * One holding on screen. The price, today's move, the profit or loss and the return are
   * null when the price couldn't be fetched; the market value is then what was paid.
   *
   * @param ticker the stock's ticker
   * @param quantity how many shares are held
   * @param averageCostCents the average cost of one share
   * @param priceCents the latest price of one share, or null
   * @param marketValueCents the price times the quantity
   * @param todayCents how much the holding moved today, or null
   * @param unrealizedCents the unrealized profit or loss, or null
   * @param returnPercent the profit or loss as a percentage of what was paid, or null
   */
  public record Row(
      String ticker,
      long quantity,
      long averageCostCents,
      Long priceCents,
      long marketValueCents,
      Long todayCents,
      Long unrealizedCents,
      BigDecimal returnPercent) {
  }
}
