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
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import usecase.tradehistory.TradeHistoryInputData;
import usecase.tradehistory.TradeHistoryOutputBoundary;
import usecase.tradehistory.TradeHistoryOutputData;

/** Tests for {@link TradeHistoryView}. */
class TradeHistoryViewTest {
  /** A presenter that ignores everything, for tests that only look at requests. */
  private static final class IgnoringPresenter implements TradeHistoryOutputBoundary {
    @Override
    public void prepareSuccessView(TradeHistoryOutputData output) {
      // ignored
    }

    @Override
    public void prepareFailView(String message) {
      // ignored
    }
  }

  private TradeHistoryViewModel viewModel;
  private TradeHistoryView view;

  @BeforeEach
  void setUp() {
    viewModel = new TradeHistoryViewModel();
    view = new TradeHistoryView(viewModel);
  }

  private static void flushSwingQueue() throws Exception {
    SwingUtilities.invokeAndWait(() -> { });
  }

  @Test
  void stateChange_withTrades_showsFormattedRows() throws Exception {
    viewModel.setState(new TradeHistoryState(List.of(
        new TradeHistoryState.Row("AAPL", 10, 23_140, 231_400, "2026-11-01 10:30 UTC")), null));
    flushSwingQueue();

    assertEquals(1, view.table.getRowCount());
    assertEquals("2026-11-01 10:30 UTC", view.table.getValueAt(0, 0));
    assertEquals("AAPL", view.table.getValueAt(0, 1));
    assertEquals(10L, view.table.getValueAt(0, 2));
    assertEquals("$231.40", view.table.getValueAt(0, 3));
    assertEquals("$2,314.00", view.table.getValueAt(0, 4));
  }

  @Test
  void stateChange_withError_showsErrorMessage() throws Exception {
    viewModel.setState(new TradeHistoryState(List.of(), "Dates must look like 2026-11-30."));
    flushSwingQueue();

    assertEquals("Dates must look like 2026-11-30.", view.errorLabel.getText());
  }

  @Test
  void stateChange_backToEmpty_clearsTableAndError() throws Exception {
    viewModel.setState(new TradeHistoryState(List.of(
        new TradeHistoryState.Row("AAPL", 1, 100, 100, "")), "oops"));
    flushSwingQueue();
    viewModel.clearUserData();
    flushSwingQueue();

    assertEquals(0, view.table.getRowCount());
    assertEquals(" ", view.errorLabel.getText());
  }

  @Test
  void clickApply_withFilters_sendsThemToControllerOffTheSwingThread() throws Exception {
    List<TradeHistoryInputData> requests = Collections.synchronizedList(new ArrayList<>());
    List<Thread> threads = Collections.synchronizedList(new ArrayList<>());
    view.setController(new TradeHistoryController(input -> {
      requests.add(input);
      threads.add(Thread.currentThread());
    }, new IgnoringPresenter()));
    view.tickerField.setText("AAPL");
    view.fromField.setText("2026-11-01");
    view.toField.setText("2026-11-30");

    view.applyButton.doClick();
    view.lastLoad.get();

    assertEquals(1, requests.size());
    assertEquals("AAPL", requests.get(0).ticker());
    assertEquals(LocalDate.of(2026, 11, 1), requests.get(0).from());
    assertEquals(LocalDate.of(2026, 11, 30), requests.get(0).to());
    assertFalse(threads.get(0).getName().startsWith("AWT-EventQueue"));
    assertTrue(waitUntilEnabled(), "Apply should be enabled again once loading is done");
  }

  /** SwingWorker reports back on the Swing thread after a short delay, so wait for it. */
  private boolean waitUntilEnabled() throws Exception {
    for (int i = 0; i < 100; i++) {
      flushSwingQueue();
      if (view.applyButton.isEnabled()) {
        return true;
      }
      Thread.sleep(20);
    }
    return false;
  }

  @Test
  void clickApply_withNoController_doesNothing() {
    view.applyButton.doClick();

    assertTrue(view.applyButton.isEnabled());
  }
}
