package interfaceadapter.tradehistory;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Objects;
import usecase.tradehistory.TradeHistoryInputBoundary;
import usecase.tradehistory.TradeHistoryInputData;
import usecase.tradehistory.TradeHistoryOutputBoundary;

/** Turns what the user typed on the Trade history screen into a request. */
public class TradeHistoryController {

  /** Shown when a date is not written as yyyy-MM-dd. */
  public static final String BAD_DATE = "Dates must look like 2026-11-30.";

  private final TradeHistoryInputBoundary interactor;
  private final TradeHistoryOutputBoundary presenter;

  /**
   * Creates the controller.
   *
   * @param interactor the use case to call
   * @param presenter used to report dates that cannot be read
   * @throws NullPointerException if any argument is null
   */
  public TradeHistoryController(
      TradeHistoryInputBoundary interactor, TradeHistoryOutputBoundary presenter) {
    this.interactor = Objects.requireNonNull(interactor, "interactor");
    this.presenter = Objects.requireNonNull(presenter, "presenter");
  }

  /**
   * Loads the logged-in user's trades.
   *
   * @param ticker ticker filter, blank for all
   * @param fromText first day as yyyy-MM-dd, blank for no limit
   * @param toText last day as yyyy-MM-dd, blank for no limit
   */
  public void execute(String ticker, String fromText, String toText) {
    LocalDate from;
    LocalDate to;
    try {
      from = parse(fromText);
      to = parse(toText);
    } catch (DateTimeParseException e) {
      presenter.prepareFailView(BAD_DATE);
      return;
    }
    interactor.execute(new TradeHistoryInputData(ticker, from, to));
  }

  private static LocalDate parse(String text) {
    if (text == null || text.isBlank()) {
      return null;
    }
    return LocalDate.parse(text.trim());
  }
}
