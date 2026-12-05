package usecase.realizedgains;

/** Loads the logged-in user's realized gains report. */
public interface RealizedGainsInputBoundary {

  /**
   * Loads the report of whoever is logged in and sends it to the presenter.
   *
   * @param inputData which year to show, or all time
   */
  void execute(RealizedGainsInputData inputData);
}
