package interfaceadapter.portfolio;

import java.util.Objects;
import usecase.portfolio.PortfolioInputBoundary;

/** Asks the view-portfolio use case to load the logged-in user's portfolio. */
public class PortfolioController {

  private final PortfolioInputBoundary interactor;

  /**
   * Creates the controller.
   *
   * @param interactor the view-portfolio use case
   * @throws NullPointerException if {@code interactor} is null
   */
  public PortfolioController(PortfolioInputBoundary interactor) {
    this.interactor = Objects.requireNonNull(interactor, "interactor");
  }

  /** Loads the logged-in user's portfolio. */
  public void execute() {
    interactor.execute();
  }
}
