package usecase.tradehistory;

import java.time.LocalDate;

/**
 * The filters the user asked for. Every field is optional: null, or a blank ticker, means no
 * filter. Whose trades to list is not part of the request; the use case asks the session.
 *
 * @param ticker only trades of this ticker, or null or blank for every ticker
 * @param from the first day to include, or null for no lower limit
 * @param to the last day to include, or null for no upper limit
 */
public record TradeHistoryInputData(String ticker, LocalDate from, LocalDate to) {
}
