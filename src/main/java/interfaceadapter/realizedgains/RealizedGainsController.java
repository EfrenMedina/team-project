package interfaceadapter.realizedgains;

import java.util.Objects;
import usecase.realizedgains.RealizedGainsInputBoundary;
import usecase.realizedgains.RealizedGainsInputData;

/** Asks the realized gains use case to load the logged-in user's report. */
public class RealizedGainsController {

  private final RealizedGainsInputBoundary interactor;

  /**
   * Creates the controller.
   *
   * @param interactor the realized gains use case
   * @throws NullPointerException if {@code interactor} is null
   */
  public RealizedGainsController(RealizedGainsInputBoundary interactor) {
    this.interactor = Objects.requireNonNull(interactor, "interactor");
  }

  /**
   * Loads the report for one year, or for all time.
   *
   * @param year the calendar year to show, or null for all time
   */
  public void execute(Integer year) {
    interactor.execute(new RealizedGainsInputData(year));
  }
}
