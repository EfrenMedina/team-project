package interfaceadapter.tradehistory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import entity.Money;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import usecase.tradehistory.TradeHistoryOutputData;

/** Tests for {@link TradeHistoryPresenter}. */
class TradeHistoryPresenterTest {

  private final TradeHistoryViewModel viewModel = new TradeHistoryViewModel();
  private final TradeHistoryPresenter presenter = new TradeHistoryPresenter(viewModel);

  @Test
  void prepareSuccessView_oneRow_mapsCentsAndFormatsTime() {
    presenter.prepareSuccessView(oneRow());

    TradeHistoryState.Row row = viewModel.getState().rows().get(0);
    assertEquals("AAPL", row.ticker());
    assertEquals(10, row.quantity());
    assertEquals(23_140, row.priceCents());
    assertEquals(231_400, row.totalCents());
    assertEquals("2026-11-01 10:30 UTC", row.soldAt());
  }

  @Test
  void prepareSuccessView_afterError_clearsError() {
    presenter.prepareFailView("Something went wrong.");
    presenter.prepareSuccessView(oneRow());

    assertNull(viewModel.getState().error());
  }

  @Test
  void prepareFailView_afterSuccess_setsErrorAndKeepsRows() {
    presenter.prepareSuccessView(oneRow());
    presenter.prepareFailView("Bad dates.");

    assertEquals("Bad dates.", viewModel.getState().error());
    assertEquals(1, viewModel.getState().rows().size());
  }

  @Test
  void prepareSuccessView_tradeWithNoTime_showsBlankTime() {
    presenter.prepareSuccessView(new TradeHistoryOutputData(List.of(
        new TradeHistoryOutputData.Row(
            "t-1", "AAPL", 1, Money.ofCents(100), Money.ofCents(100), null)), false));

    assertEquals("", viewModel.getState().rows().get(0).soldAt());
  }

  @Test
  void prepareSuccessView_noTradesNoFilters_saysNoTradesYet() {
    presenter.prepareSuccessView(new TradeHistoryOutputData(List.of(), false));

    assertEquals(TradeHistoryState.NO_TRADES, viewModel.getState().emptyMessage());
  }

  @Test
  void prepareSuccessView_noTradesWithFilters_saysNothingMatches() {
    presenter.prepareSuccessView(new TradeHistoryOutputData(List.of(), true));

    assertEquals(TradeHistoryState.NO_MATCHES, viewModel.getState().emptyMessage());
  }

  private static TradeHistoryOutputData oneRow() {
    return new TradeHistoryOutputData(List.of(new TradeHistoryOutputData.Row(
        "t-1", "AAPL", 10, Money.ofCents(23_140), Money.ofCents(231_400),
        Instant.parse("2026-11-01T10:30:00Z"))), false);
  }
}
