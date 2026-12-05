package usecase.portfolio;

/** Receives the result of the view-portfolio use case. */
public interface PortfolioOutputBoundary {

  /**
   * Called when the portfolio was loaded. It can hold no holdings.
   *
   * @param outputData cash, holdings and totals
   */
  void prepareSuccessView(PortfolioOutputData outputData);

  /**
   * Called when the portfolio could not be loaded.
   *
   * @param message what went wrong, ready to show the user
   */
  void prepareFailView(String message);
}
