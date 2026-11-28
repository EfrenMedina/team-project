package usecase.tradehistory;

/** Receives the result of the trade history use case. */
public interface TradeHistoryOutputBoundary {

  /**
   * Called when the history was loaded (possibly empty).
   *
   * @param output the rows, newest first
   */
  void prepareSuccessView(TradeHistoryOutputData output);

  /**
   * Called when the request was invalid.
   *
   * @param message what went wrong
   */
  void prepareFailView(String message);
}

