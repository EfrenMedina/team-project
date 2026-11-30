package usecase.tradehistory;

/** Receives the result of the trade history use case. */
public interface TradeHistoryOutputBoundary {

  /**
   * Called when the trades were loaded. The list can be empty.
   *
   * @param outputData the trades, newest first
   */
  void prepareSuccessView(TradeHistoryOutputData outputData);

  /**
   * Called when the trades could not be listed.
   *
   * @param message what went wrong, ready to show the user
   */
  void prepareFailView(String message);
}
