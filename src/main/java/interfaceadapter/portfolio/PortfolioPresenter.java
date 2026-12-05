package interfaceadapter.portfolio;

import entity.Money;
import java.util.List;
import java.util.Objects;
import usecase.portfolio.PortfolioOutputBoundary;
import usecase.portfolio.PortfolioOutputData;

/** Turns the view-portfolio use case's result into what the Portfolio screen shows. */
public class PortfolioPresenter implements PortfolioOutputBoundary {

  private final PortfolioViewModel viewModel;

  /**
   * Creates the presenter.
   *
   * @param viewModel the Portfolio screen's view model
   * @throws NullPointerException if {@code viewModel} is null
   */
  public PortfolioPresenter(PortfolioViewModel viewModel) {
    this.viewModel = Objects.requireNonNull(viewModel, "viewModel");
  }

  /**
   * Shows the portfolio and clears any earlier error.
   *
   * @param outputData cash, holdings and totals
   */
  @Override
  public void prepareSuccessView(PortfolioOutputData outputData) {
    List<PortfolioState.Row> rows = outputData.holdings().stream()
        .map(h -> new PortfolioState.Row(
            h.ticker(),
            h.quantity(),
            h.averageCost().toCents(),
            centsOrNull(h.price()),
            h.marketValue().toCents(),
            centsOrNull(h.todayChange()),
            centsOrNull(h.unrealizedGain()),
            h.returnPercent()))
        .toList();
    viewModel.setState(new PortfolioState(
        true,
        rows,
        outputData.cash().toCents(),
        outputData.stocksValue().toCents(),
        outputData.unrealizedGain().toCents(),
        outputData.unrealizedPercent(),
        outputData.todayChange().toCents(),
        outputData.todayPercent(),
        outputData.totalValue().toCents(),
        outputData.allTimeGain().toCents(),
        outputData.allTimePercent(),
        outputData.realizedGain().toCents(),
        null,
        notice(outputData.unpricedTickers())));
  }

  /**
   * Shows the error and keeps whatever was already on screen.
   *
   * @param message what went wrong
   */
  @Override
  public void prepareFailView(String message) {
    viewModel.setState(viewModel.getState().withError(message));
  }

  /** Says which holdings are counted at cost, or null if every price was fetched. */
  static String notice(List<String> unpricedTickers) {
    if (unpricedTickers.isEmpty()) {
      return null;
    }
    return "Prices for " + String.join(", ", unpricedTickers)
        + " couldn't be loaded, so they are counted at what you paid.";
  }

  private static Long centsOrNull(Money amount) {
    return amount == null ? null : amount.toCents();
  }
}
