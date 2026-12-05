package usecase.realizedgains;

/** Receives the result of the realized gains use case. */
public interface RealizedGainsOutputBoundary {

  /**
   * Called when the report was loaded. It can hold no sales.
   *
   * @param outputData the sales and their totals
   */
  void prepareSuccessView(RealizedGainsOutputData outputData);

  /**
   * Called when the report could not be loaded.
   *
   * @param message what went wrong, ready to show the user
   */
  void prepareFailView(String message);
}
