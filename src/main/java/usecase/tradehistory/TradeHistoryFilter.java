package usecase.tradehistory;

import java.time.Instant;
import java.util.Objects;

/**
 * Which trades to read from storage. A null ticker or date means no limit on it.
 *
 * @param accountId the account whose trades are wanted; matched against each trade's buyer id
 * @param ticker the upper-case ticker to keep, or null for every ticker
 * @param from the earliest trade time to keep, included, or null for no lower limit
 * @param toExclusive trades must be strictly before this time, or null for no upper limit
 */
public record TradeHistoryFilter(
    String accountId, String ticker, Instant from, Instant toExclusive) {

  /**
   * Creates the filter.
   *
   * @throws NullPointerException if {@code accountId} is null
   */
  public TradeHistoryFilter {
    Objects.requireNonNull(accountId, "accountId");
  }
}
