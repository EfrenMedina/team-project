package usecase.tradehistory;

import java.time.Instant;

/**
 * Filter handed to the data access layer. Null fields mean no filter.
 *
 * @param accountId the account to read; matched against each trade's buyer id
 * @param ticker upper-case ticker, or null
 * @param from earliest soldAt to include (inclusive), or null
 * @param toExclusive soldAt must be before this, or null
 */
public record TradeHistoryFilter(
  String accountId, String ticker, Instant from, Instant toExclusive) {
}
