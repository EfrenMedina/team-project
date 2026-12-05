package usecase.portfolio;

/** Loads the logged-in user's portfolio. */
public interface PortfolioInputBoundary {

  /** Loads the portfolio of whoever is logged in and sends it to the presenter. */
  void execute();
}
