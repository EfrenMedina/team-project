package interfaceadapter.tradehistory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import usecase.tradehistory.TradeHistoryInputBoundary;
import usecase.tradehistory.TradeHistoryInputData;
import usecase.tradehistory.TradeHistoryOutputBoundary;
import usecase.tradehistory.TradeHistoryOutputData;

/** Tests for {@link TradeHistoryController}. */
class TradeHistoryControllerTest {

  /** Remembers the request it was given. */
  private static final class FakeInteractor implements TradeHistoryInputBoundary {
    private TradeHistoryInputData received;

    @Override
    public void execute(TradeHistoryInputData inputData) {
      received = inputData;
    }
  }

  /** Remembers the failure message it was given. */
  private static final class FakePresenter implements TradeHistoryOutputBoundary {
    private String failure;

    @Override
    public void prepareSuccessView(TradeHistoryOutputData outputData) {
      // Not used by the controller.
    }

    @Override
    public void prepareFailView(String message) {
      failure = message;
    }
  }

  private final FakeInteractor interactor = new FakeInteractor();
  private final FakePresenter presenter = new FakePresenter();
  private final TradeHistoryController controller =
      new TradeHistoryController(interactor, presenter);

  @Test
  void execute_validDates_passesParsedInput() {
    controller.execute("aapl", "2026-11-01", " 2026-11-30 ");

    assertEquals(
        new TradeHistoryInputData("aapl", LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30)),
        interactor.received);
  }

  @Test
  void execute_blankDates_passesNullDates() {
    controller.execute("", "  ", null);

    assertNull(interactor.received.from());
    assertNull(interactor.received.to());
  }

  @Test
  void execute_badDate_presentsErrorAndSkipsInteractor() {
    controller.execute("", "11/01/2026", "");

    assertEquals(TradeHistoryController.BAD_DATE, presenter.failure);
    assertNull(interactor.received);
  }
}
