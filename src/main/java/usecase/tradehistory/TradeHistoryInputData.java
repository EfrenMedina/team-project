package usecase.tradehistory;

import java.time.LocalDate;

/**
 * What the user asked for. Every field is optional: null (or a blank ticker) means no filter.
 * Whose trades to list is not part of the request; the use case asks the session.
 *
 * @param ticker only trades of this ticker, or null/blank for all
 * @param from first day to include, or null
 * @param to last day to include, or null
 */
public record TradeHistoryInputData(String ticker, LocalDate from, LocalDate to) {
}
