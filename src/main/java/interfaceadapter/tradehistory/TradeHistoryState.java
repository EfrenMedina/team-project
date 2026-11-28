package interfaceadapter.tradehistory;

import java.util.List;
import java.util.Objects;

/**
 * What the Trade history screen shows. Money is in cents; the screen formats it.
 *
 * @param rows the trades to show, newest first
 * @param error the message to show above the table, or {@code null} for none
 */
public record TradeHistoryState(List<Row> rows, String error) {

  /** No trades and no error, as shown before anything is loaded or after logout. */
  public static final TradeHistoryState EMPTY = new TradeHistoryState(List.of(), null);

  /**
   * Creates the state.
   *
   * @throws NullPointerException if {@code rows} is null
   */
  public TradeHistoryState {
    rows = List.copyOf(Objects.requireNonNull(rows, "rows"));
  }

  /**
   * One displayed trade.
   *
   * @param ticker the stock ticker
   * @param quantity number of shares
   * @param priceCents price per share in cents
   * @param totalCents quantity times price, in cents
   * @param soldAt the trade time, already formatted
   */
  public record Row(
      String ticker, long quantity, long priceCents, long totalCents, String soldAt) {
  }
}
