package interfaceadapter.tradehistory;

import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import usecase.tradehistory.TradeHistoryOutputBoundary;
import usecase.tradehistory.TradeHistoryOutputData;

/** Turns the trade history use case's result into what the Trade history screen shows. */
public class TradeHistoryPresenter implements TradeHistoryOutputBoundary {

  private static final DateTimeFormatter WHEN =
      DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'").withZone(ZoneOffset.UTC);

  private final TradeHistoryViewModel viewModel;

  /**
   * Creates the presenter.
   *
   * @param viewModel the Trade history screen's view model
   * @throws NullPointerException if {@code viewModel} is null
   */
  public TradeHistoryPresenter(TradeHistoryViewModel viewModel) {
    this.viewModel = Objects.requireNonNull(viewModel, "viewModel");
  }

  /**
   * Shows the trades and clears any earlier error.
   *
   * @param outputData the trades, newest first
   */
  @Override
  public void prepareSuccessView(TradeHistoryOutputData outputData) {
    List<TradeHistoryState.Row> rows = outputData.rows().stream()
        .map(row -> new TradeHistoryState.Row(
            row.ticker(),
            row.quantity(),
            row.pricePerShare().toCents(),
            row.total().toCents(),
            row.soldAt() == null ? "" : WHEN.format(row.soldAt())))
        .toList();
    String emptyMessage =
        outputData.filtered() ? TradeHistoryState.NO_MATCHES : TradeHistoryState.NO_TRADES;
    viewModel.setState(new TradeHistoryState(rows, null, emptyMessage));
  }

  /**
   * Shows the error and keeps the trades that were already on screen.
   *
   * @param message what went wrong
   */
  @Override
  public void prepareFailView(String message) {
    TradeHistoryState old = viewModel.getState();
    viewModel.setState(new TradeHistoryState(old.rows(), message, old.emptyMessage()));
  }
}
