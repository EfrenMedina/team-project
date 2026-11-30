package interfaceadapter.tradehistory;

import java.util.List;
import java.util.Objects;

/**
 * What the Trade history screen shows. Money is in cents; the screen formats it.
 *
 * @param rows the trades to show, newest first
 * @param error the message to show above the table, or {@code null} for none
 * @param emptyMessage what to show instead of the table when there are no rows
 */
public record TradeHistoryState(List<Row> rows, String error, String emptyMessage) {

  /** Shown when the user has no trades at all. */
  public static final String NO_TRADES = "No trades yet.";

  /** Shown when the user has trades but none match the filters. */
  public static final String NO_MATCHES = "No trades match your filters.";

  /** No trades and no error, as shown before anything is loaded and after logout. */
  public static final TradeHistoryState EMPTY =
      new TradeHistoryState(List.of(), null, NO_TRADES);

  /**
   * Creates the state.
   *
   * @throws NullPointerException if {@code rows} or {@code emptyMessage} is null
   */
  public TradeHistoryState {
    rows = List.copyOf(Objects.requireNonNull(rows, "rows"));
    Objects.requireNonNull(emptyMessage, "emptyMessage");
  }

  /**
   * One trade on screen.
   *
   * @param ticker the stock ticker
   * @param quantity the number of shares
   * @param priceCents the price of one share, in cents
   * @param totalCents the quantity times the price, in cents
   * @param soldAt the trade time, already formatted
   */
  public record Row(
      String ticker, long quantity, long priceCents, long totalCents, String soldAt) {
  }
}
