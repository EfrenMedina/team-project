package usecase.tradehistory;

/** Entry point to the trade history use case. */
public interface TradeHistoryInputBoundary {

  /**
   * Lists trades, newest first.
   *
   * @param input the filters
   */
  void execute(TradeHistoryInputData input);
}

