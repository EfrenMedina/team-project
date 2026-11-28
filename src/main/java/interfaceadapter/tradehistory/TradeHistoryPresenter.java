package interfaceadapter.tradehistory;

import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import usecase.tradehistory.TradeHistoryOutputBoundary;
import usecase.tradehistory.TradeHistoryOutputData;

/** Turns the trade history use case's result into view model state. */
public class TradeHistoryPresenter implements TradeHistoryOutputBoundary {

  private static final DateTimeFormatter WHEN =
      DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'").withZone(ZoneOffset.UTC);

  private final TradeHistoryViewModel viewModel;

  /**
   * Creates the presenter.
   *
   * @param viewModel the view model to update
   * @throws NullPointerException if {@code viewModel} is null
   */
  public TradeHistoryPresenter(TradeHistoryViewModel viewModel) {
    this.viewModel = Objects.requireNonNull(viewModel, "viewModel");
  }

  /**
   * Shows the trades and clears any earlier error.
   *
   * @param output the trades, newest first
   */
  @Override
  public void prepareSuccessView(TradeHistoryOutputData output) {
    List<TradeHistoryState.Row> rows = output.rows().stream()
        .map(r -> new TradeHistoryState.Row(
            r.ticker(),
            r.quantity(),
            r.pricePerShare().toCents(),
            r.total().toCents(),
            r.soldAt() == null ? "" : WHEN.format(r.soldAt())))
        .toList();
    viewModel.setState(new TradeHistoryState(rows, null));
  }

  /**
   * Shows the error and keeps the trades that were already on screen.
   *
   * @param message what went wrong
   */
  @Override
  public void prepareFailView(String message) {
    viewModel.setState(new TradeHistoryState(viewModel.getState().rows(), message));
  }
}
