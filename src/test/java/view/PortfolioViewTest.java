package view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import interfaceadapter.ViewManagerModel;
import interfaceadapter.ViewNames;
import interfaceadapter.navigation.NavigationController;
import interfaceadapter.portfolio.PortfolioController;
import interfaceadapter.portfolio.PortfolioState;
import interfaceadapter.portfolio.PortfolioViewModel;
import java.awt.Component;
import java.awt.Container;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.swing.AbstractButton;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Tests for {@link PortfolioView}. */
class PortfolioViewTest {

  private static final String MINUS = "−";

  private PortfolioViewModel viewModel;
  private ViewManagerModel viewManagerModel;
  private PortfolioView view;
  private final List<String> opened = new ArrayList<>();

  @BeforeEach
  void setUp() {
    viewModel = new PortfolioViewModel();
    viewManagerModel = new ViewManagerModel();
    view = new PortfolioView(viewModel, new NavigationController(viewManagerModel));
    view.setOpenStock(opened::add);
  }

  @Test
  void stateChange_showsHoldingsWithSignsAndTotalRow() throws Exception {
    viewModel.setState(sample(null, null));
    flushSwingThread();

    assertEquals(3, view.table.getRowCount());
    assertEquals("AAPL", view.table.getValueAt(0, 0));
    assertEquals(10L, view.table.getValueAt(0, 1));
    assertEquals("$227.80", view.table.getValueAt(0, 2));
    assertEquals("$232.14", view.table.getValueAt(0, 3));
    assertEquals("$2,321.40", view.table.getValueAt(0, 4));
    assertEquals("+$25.70", view.table.getValueAt(0, 5));
    assertEquals("+$43.40", view.table.getValueAt(0, 6));
    assertEquals("+1.91%", view.table.getValueAt(0, 7));
    assertEquals(MINUS + "$27.92", view.table.getValueAt(1, 5));
    assertEquals(MINUS + "$140.80", view.table.getValueAt(1, 6));
    assertEquals(MINUS + "6.55%", view.table.getValueAt(1, 7));
    assertEquals("Total", view.table.getValueAt(2, 0));
    assertEquals("$4,331.80", view.table.getValueAt(2, 4));
    assertEquals(MINUS + "$97.40", view.table.getValueAt(2, 6));
  }

  @Test
  void stateChange_showsTotalsAndCards() throws Exception {
    viewModel.setState(sample(null, null));
    flushSwingThread();

    assertEquals("$5,273.55", view.totalValueLabel.getText());
    assertEquals(MINUS + "$2.22 (" + MINUS + "0.04%) Today", view.todayLabel.getText());
    assertEquals(MINUS + "$97.40 (" + MINUS + "0.97%) All time", view.allTimeLabel.getText());
    assertEquals("$4,331.80", view.stocksLabel.getText());
    assertEquals("2 holdings", view.holdingsLabel.getText());
    assertEquals("$941.75", view.cashLabel.getText());
    assertEquals(MINUS + "$97.40", view.unrealizedLabel.getText());
    assertEquals(MINUS + "2.20%", view.unrealizedPercentLabel.getText());
    assertEquals("+$90.95", view.realizedLabel.getText());
    assertEquals(Theme.DOWN, view.unrealizedLabel.getForeground());
    assertEquals(Theme.UP, view.realizedLabel.getForeground());
  }

  @Test
  void unpricedHolding_showsDashesAndTheNotice() throws Exception {
    PortfolioState state = new PortfolioState(true, List.of(
        new PortfolioState.Row("MSFT", 1, 30_000, null, 30_000, null, null, null)),
        0, 30_000, 0, BigDecimal.ZERO, 0, BigDecimal.ZERO, 30_000, 0, BigDecimal.ZERO, 0,
        null, "Prices for MSFT couldn't be loaded.");
    viewModel.setState(state);
    flushSwingThread();

    assertEquals("—", view.table.getValueAt(0, 3));
    assertEquals("$300.00", view.table.getValueAt(0, 4));
    assertEquals("—", view.table.getValueAt(0, 6));
    assertEquals("Prices for MSFT couldn't be loaded.", view.messageLabel.getText());
    assertEquals("1 holding", view.holdingsLabel.getText());
  }

  @Test
  void error_isShownInsteadOfTheNotice() throws Exception {
    viewModel.setState(sample("Please log in to see your portfolio.", "a notice"));
    flushSwingThread();

    assertEquals("Please log in to see your portfolio.", view.messageLabel.getText());
    assertEquals(Theme.DOWN, view.messageLabel.getForeground());
  }

  @Test
  void emptyState_showsDashesAndNoRows() throws Exception {
    viewModel.setState(sample(null, null));
    flushSwingThread();

    viewModel.clearUserData();
    flushSwingThread();

    assertEquals(0, view.table.getRowCount());
    assertEquals("—", view.totalValueLabel.getText());
    assertEquals("—", view.cashLabel.getText());
    assertEquals(" ", view.messageLabel.getText());
  }

  @Test
  void loadedWithNoHoldings_showsTheEmptyMessageAndCash() throws Exception {
    viewModel.setState(new PortfolioState(true, List.of(), 1_000_000, 0, 0, BigDecimal.ZERO,
        0, BigDecimal.ZERO, 1_000_000, 0, BigDecimal.ZERO, 0, null, null));
    flushSwingThread();

    assertEquals(0, view.table.getRowCount());
    assertEquals("$10,000.00", view.totalValueLabel.getText());
    assertEquals("$0.00 (0.00%) Today", view.todayLabel.getText());
    assertEquals(PortfolioState.NO_HOLDINGS, view.emptyLabel.getText());
  }

  @Test
  void clickingHolding_opensItsStock_butTheTotalRowDoesNothing() throws Exception {
    viewModel.setState(sample(null, null));
    flushSwingThread();

    onSwingThread(() -> {
      view.clickRow(1);
      view.clickRow(2);
      view.clickRow(-1);
    });

    assertEquals(List.of("TSLA"), opened);
  }

  @Test
  void seeRealizedGains_opensTheRealizedGainsScreen() throws Exception {
    AbstractButton link = findButton("See Realized gains ›");

    onSwingThread(link::doClick);

    assertEquals(ViewNames.REALIZED_GAINS, viewManagerModel.getState());
  }

  @Test
  void open_loadsInTheBackground() throws Exception {
    CountDownLatch called = new CountDownLatch(1);
    view.setController(new PortfolioController(called::countDown));

    onSwingThread(view::open);
    view.lastLoad.get(5, TimeUnit.SECONDS);

    assertTrue(called.await(1, TimeUnit.SECONDS));
  }

  @Test
  void open_whileLoading_doesNotStartAnother() throws Exception {
    CountDownLatch release = new CountDownLatch(1);
    List<Integer> calls = new ArrayList<>();
    view.setController(new PortfolioController(() -> {
      calls.add(1);
      try {
        release.await(5, TimeUnit.SECONDS);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
    }));

    onSwingThread(view::open);
    var first = view.lastLoad;
    onSwingThread(view::open);
    release.countDown();
    first.get(5, TimeUnit.SECONDS);

    assertEquals(first, view.lastLoad);
    assertEquals(1, calls.size());
  }

  @Test
  void open_withNoController_doesNothing() throws Exception {
    onSwingThread(view::open);

    assertEquals(null, view.lastLoad);
  }

  @Test
  void signedPercent_writesTheSign() {
    assertEquals("+1.09%", PortfolioView.signedPercent(new BigDecimal("1.09")));
    assertEquals(MINUS + "6.55%", PortfolioView.signedPercent(new BigDecimal("-6.55")));
    assertEquals("0.00%", PortfolioView.signedPercent(BigDecimal.ZERO));
  }

  // ---- Helpers ----

  /** AAPL up and TSLA down, from wireframe 07. */
  private static PortfolioState sample(String error, String notice) {
    return new PortfolioState(true, List.of(
        new PortfolioState.Row("AAPL", 10, 22_780, 23_214L, 232_140, 2_570L, 4_340L,
            new BigDecimal("1.91")),
        new PortfolioState.Row("TSLA", 8, 26_890, 25_130L, 201_040, -2_792L, -14_080L,
            new BigDecimal("-6.55"))),
        94_175, 433_180, -9_740, new BigDecimal("-2.20"), -222, new BigDecimal("-0.04"),
        527_355, -9_740, new BigDecimal("-0.97"), 9_095, error, notice);
  }

  private AbstractButton findButton(String text) {
    List<AbstractButton> found = new ArrayList<>();
    collect(view, text, found);
    return found.get(0);
  }

  private static void collect(Container root, String text, List<AbstractButton> out) {
    for (Component c : root.getComponents()) {
      if (c instanceof AbstractButton b && text.equals(b.getText())) {
        out.add(b);
      }
      if (c instanceof Container child) {
        collect(child, text, out);
      }
    }
  }

  private static void onSwingThread(Runnable action) throws Exception {
    SwingUtilities.invokeAndWait(action);
  }

  private static void flushSwingThread() throws Exception {
    SwingUtilities.invokeAndWait(() -> { });
  }
}
