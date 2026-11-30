package view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import interfaceadapter.tradehistory.TradeHistoryController;
import interfaceadapter.tradehistory.TradeHistoryState;
import interfaceadapter.tradehistory.TradeHistoryViewModel;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import usecase.tradehistory.TradeHistoryInputBoundary;
import usecase.tradehistory.TradeHistoryInputData;
import usecase.tradehistory.TradeHistoryOutputBoundary;
import usecase.tradehistory.TradeHistoryOutputData;

/** Tests for {@link TradeHistoryView}. */
class TradeHistoryViewTest {

  /** A presenter that ignores everything, for tests that only look at requests. */
  private static final class IgnoringPresenter implements TradeHistoryOutputBoundary {
    @Override
    public void prepareSuccessView(TradeHistoryOutputData outputData) {
      // Ignored.
    }

    @Override
    public void prepareFailView(String message) {
      // Ignored.
    }
  }

  private TradeHistoryViewModel viewModel;
  private TradeHistoryView view;

  @BeforeEach
  void setUp() {
    viewModel = new TradeHistoryViewModel();
    view = new TradeHistoryView(viewModel);
  }

  @Test
  void stateChange_withTrades_showsFormattedRows() throws Exception {
    viewModel.setState(new TradeHistoryState(List.of(
        new TradeHistoryState.Row("AAPL", 10, 23_140, 231_400, "2026-11-01 10:30 UTC")),
        null, TradeHistoryState.NO_TRADES));
    flushSwingThread();

    assertEquals(1, view.table.getRowCount());
    assertEquals("2026-11-01 10:30 UTC", view.table.getValueAt(0, 0));
    assertEquals("AAPL", view.table.getValueAt(0, 1));
    assertEquals(10L, view.table.getValueAt(0, 2));
    assertEquals("$231.40", view.table.getValueAt(0, 3));
    assertEquals("$2,314.00", view.table.getValueAt(0, 4));
  }

  @Test
  void stateChange_withError_showsErrorMessage() throws Exception {
    viewModel.setState(new TradeHistoryState(
        List.of(), "Dates must look like 2026-11-30.", TradeHistoryState.NO_TRADES));
    flushSwingThread();

    assertEquals("Dates must look like 2026-11-30.", view.errorLabel.getText());
  }

  @Test
  void stateChange_noMatches_showsNoMatchesMessage() throws Exception {
    viewModel.setState(new TradeHistoryState(List.of(), null, TradeHistoryState.NO_MATCHES));
    flushSwingThread();

    assertEquals(TradeHistoryState.NO_MATCHES, view.emptyLabel.getText());
  }

  @Test
  void searchWithNoResults_keepsTheFilters() throws Exception {
    view.tickerField.setText("MSFT");

    viewModel.setState(TradeHistoryState.EMPTY);
    flushSwingThread();

    assertEquals("MSFT", view.tickerField.getText());
  }

  @Test
  void logout_clearsTableErrorAndFilters() throws Exception {
    viewModel.setState(new TradeHistoryState(List.of(
        new TradeHistoryState.Row("AAPL", 1, 100, 100, "")), "oops",
        TradeHistoryState.NO_MATCHES));
    view.tickerField.setText("AAPL");
    view.fromField.setText("2026-11-01");
    view.toField.setText("2026-11-30");
    flushSwingThread();

    viewModel.clearUserData();
    flushSwingThread();

    assertEquals(0, view.table.getRowCount());
    assertEquals(" ", view.errorLabel.getText());
    assertEquals(TradeHistoryState.NO_TRADES, view.emptyLabel.getText());
    assertEquals("", view.tickerField.getText());
    assertEquals("", view.fromField.getText());
    assertEquals("", view.toField.getText());
  }

  @Test
  void clickApply_withFilters_sendsThemToControllerOffTheSwingThread() throws Exception {
    List<TradeHistoryInputData> requests = Collections.synchronizedList(new ArrayList<>());
    List<Thread> threads = Collections.synchronizedList(new ArrayList<>());
    view.setController(controller(input -> {
      requests.add(input);
      threads.add(Thread.currentThread());
    }));
    view.tickerField.setText("AAPL");
    view.fromField.setText("2026-11-01");
    view.toField.setText("2026-11-30");

    onSwingThread(() -> view.applyButton.doClick());
    view.lastLoad.get(5, TimeUnit.SECONDS);

    assertEquals(1, requests.size());
    assertEquals("AAPL", requests.get(0).ticker());
    assertEquals(LocalDate.of(2026, 11, 1), requests.get(0).from());
    assertEquals(LocalDate.of(2026, 11, 30), requests.get(0).to());
    assertFalse(SwingUtilities.isEventDispatchThread());
    assertFalse(threads.get(0).getName().startsWith("AWT-EventQueue"));
    assertTrue(waitUntilApplyEnabled(), "Apply should be enabled again once loading is done");
  }

  @Test
  void pressEnter_whileLoading_doesNotStartAnotherLoad() throws Exception {
    CountDownLatch release = new CountDownLatch(1);
    List<TradeHistoryInputData> requests = Collections.synchronizedList(new ArrayList<>());
    view.setController(controller(input -> {
      requests.add(input);
      try {
        release.await(5, TimeUnit.SECONDS);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
    }));

    onSwingThread(() -> view.applyButton.doClick());
    onSwingThread(() -> {
      view.tickerField.setText("MSFT");
      view.tickerField.postActionEvent();
    });
    release.countDown();
    view.lastLoad.get(5, TimeUnit.SECONDS);

    assertEquals(1, requests.size());
  }

  @Test
  void pressEnter_whenIdle_loads() throws Exception {
    List<TradeHistoryInputData> requests = Collections.synchronizedList(new ArrayList<>());
    view.setController(controller(requests::add));

    onSwingThread(() -> {
      view.tickerField.setText("MSFT");
      view.tickerField.postActionEvent();
    });
    view.lastLoad.get(5, TimeUnit.SECONDS);

    assertEquals(1, requests.size());
    assertEquals("MSFT", requests.get(0).ticker());
  }

  @Test
  void clickApply_withNoController_doesNothing() {
    view.applyButton.doClick();

    assertTrue(view.applyButton.isEnabled());
  }

  private static TradeHistoryController controller(TradeHistoryInputBoundary interactor) {
    return new TradeHistoryController(interactor, new IgnoringPresenter());
  }

  /** SwingWorker re-enables Apply on the Swing thread a little later, so wait for it. */
  private boolean waitUntilApplyEnabled() throws Exception {
    for (int i = 0; i < 100; i++) {
      flushSwingThread();
      if (view.applyButton.isEnabled()) {
        return true;
      }
      Thread.sleep(20);
    }
    return false;
  }

  private static void onSwingThread(Runnable action) throws Exception {
    SwingUtilities.invokeAndWait(action);
  }

  private static void flushSwingThread() throws Exception {
    SwingUtilities.invokeAndWait(() -> { });
  }
}
