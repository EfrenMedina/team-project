package usecase.tradehistory;

import entity.Money;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * The trades to show.
 *
 * @param rows the trades, newest first
 * @param filtered whether any filter was used, so the screen can tell "no trades yet" apart
 *     from "nothing matches"
 */
public record TradeHistoryOutputData(List<Row> rows, boolean filtered) {

  /**
   * Creates the output data.
   *
   * @throws NullPointerException if {@code rows} is null
   */
  public TradeHistoryOutputData {
    rows = List.copyOf(Objects.requireNonNull(rows, "rows"));
  }

  /**
   * One trade.
   *
   * @param id the trade's unique id
   * @param ticker the stock ticker
   * @param quantity the number of shares
   * @param pricePerShare the price of one share
   * @param total the quantity times the price
   * @param soldAt when the trade happened
   */
  public record Row(
      String id, String ticker, long quantity, Money pricePerShare, Money total,
      Instant soldAt) {
  }
}
