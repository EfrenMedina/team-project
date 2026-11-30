package usecase.tradehistory;

/** Starts the trade history use case. */
public interface TradeHistoryInputBoundary {

  /**
   * Lists the logged-in user's trades that match the filters, newest first.
   *
   * @param inputData the ticker and date filters
   */
  void execute(TradeHistoryInputData inputData);
}
