package usecase.tradehistory;

import entity.Money;
import java.time.Instant;
import java.util.List;

/**
 * The trade rows to show.
 *
 * @param rows trades, newest first
 */
public record TradeHistoryOutputData(List<Row> rows) {

  /**
   * One trade.
   *
   * @param id the trade's unique id
   * @param ticker the stock ticker
   * @param quantity number of shares
   * @param pricePerShare price of one share
   * @param total quantity times price
   * @param soldAt when the trade happened
   */
  public record Row(String id, String ticker, long quantity,
                    Money pricePerShare, Money total, Instant soldAt) {
  }
}
