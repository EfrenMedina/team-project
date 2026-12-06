package interfaceadapter.realizedgains;

import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import usecase.realizedgains.RealizedGainsOutputBoundary;
import usecase.realizedgains.RealizedGainsOutputData;

/** Turns the realized gains use case's result into what the Realized gains screen shows. */
public class RealizedGainsPresenter implements RealizedGainsOutputBoundary {

  /** Sale dates, in UTC like trade history. */
  private static final DateTimeFormatter DATE =
      DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH).withZone(ZoneOffset.UTC);

  private final RealizedGainsViewModel viewModel;

  /**
   * Creates the presenter.
   *
   * @param viewModel the Realized gains screen's view model
   * @throws NullPointerException if {@code viewModel} is null
   */
  public RealizedGainsPresenter(RealizedGainsViewModel viewModel) {
    this.viewModel = Objects.requireNonNull(viewModel, "viewModel");
  }

  /**
   * Shows the report and clears any earlier error.
   *
   * @param outputData the sales and their totals
   */
  @Override
  public void prepareSuccessView(RealizedGainsOutputData outputData) {
    List<RealizedGainsState.Row> rows = outputData.sales().stream()
        .map(s -> new RealizedGainsState.Row(
            DATE.format(s.soldAt()),
            s.ticker(),
            s.quantity(),
            s.proceeds().toCents(),
            s.costBasis().toCents(),
            s.fees().toCents(),
            s.gain().toCents(),
            s.returnPercent()))
        .toList();
    List<RealizedGainsState.Bar> bars = outputData.bySymbol().stream()
        .map(b -> new RealizedGainsState.Bar(b.ticker(), b.gain().toCents()))
        .toList();
    viewModel.setState(new RealizedGainsState(
        true,
        outputData.year(),
        outputData.years(),
        rows,
        bars,
        outputData.totalProceeds().toCents(),
        outputData.totalCostBasis().toCents(),
        outputData.totalFees().toCents(),
        outputData.netGain().toCents(),
        outputData.returnPercent(),
        outputData.gains().toCents(),
        outputData.gainCount(),
        outputData.losses().toCents(),
        outputData.lossCount(),
        emptyMessage(outputData.year()),
        null));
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

  /** What to show when there are no sales to list. */
  static String emptyMessage(Integer year) {
    if (year == null) {
      return RealizedGainsState.NO_SALES;
    }
    return "You didn't sell any shares in " + year + ".";
  }
}
