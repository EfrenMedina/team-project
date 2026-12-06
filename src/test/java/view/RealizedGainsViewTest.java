package view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import interfaceadapter.realizedgains.RealizedGainsController;
import interfaceadapter.realizedgains.RealizedGainsState;
import interfaceadapter.realizedgains.RealizedGainsViewModel;
import java.awt.image.BufferedImage;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Tests for {@link RealizedGainsView} and {@link GainBarChart}. */
class RealizedGainsViewTest {

  private static final String MINUS = "−";

  private RealizedGainsViewModel viewModel;
  private RealizedGainsView view;

  @BeforeEach
  void setUp() {
    viewModel = new RealizedGainsViewModel();
    view = new RealizedGainsView(viewModel);
  }

  @Test
  void stateChange_showsSalesWithSignsAndTotalRow() throws Exception {
    viewModel.setState(sample(null, null));
    flushSwingThread();

    assertEquals(3, view.table.getRowCount());
    assertEquals("Oct 24, 2026", view.table.getValueAt(0, 0));
    assertEquals("TSLA", view.table.getValueAt(0, 1));
    assertEquals(2L, view.table.getValueAt(0, 2));
    assertEquals("$510.20", view.table.getValueAt(0, 3));
    assertEquals("$537.80", view.table.getValueAt(0, 4));
    assertEquals("$9.90", view.table.getValueAt(0, 5));
    assertEquals(MINUS + "$27.60", view.table.getValueAt(0, 6));
    assertEquals(MINUS + "5.13%", view.table.getValueAt(0, 7));
    assertEquals("+$62.30", view.table.getValueAt(1, 6));
    assertEquals("Total", view.table.getValueAt(2, 0));
    assertEquals("$1,430.70", view.table.getValueAt(2, 3));
    assertEquals("$9.90", view.table.getValueAt(2, 5));
    assertEquals("+$34.70", view.table.getValueAt(2, 6));
    assertEquals("+2.49%", view.table.getValueAt(2, 7));
  }

  @Test
  void stateChange_showsTheCardsColouredBySign() throws Exception {
    viewModel.setState(sample(null, null));
    flushSwingThread();

    assertEquals("+$34.70", view.netLabel.getText());
    assertEquals("2 sales", view.netCountLabel.getText());
    assertEquals("+$62.30", view.gainsLabel.getText());
    assertEquals("1 sale", view.gainCountLabel.getText());
    assertEquals(MINUS + "$27.60", view.lossesLabel.getText());
    assertEquals("1 sale", view.lossCountLabel.getText());
    assertEquals(Theme.UP, view.netLabel.getForeground());
    assertEquals(Theme.DOWN, view.lossesLabel.getForeground());
  }

  @Test
  void stateChange_drawsOneBarPerSymbol() throws Exception {
    viewModel.setState(sample(null, null));
    flushSwingThread();

    assertEquals(2, view.chart.getBars().size());
    assertEquals("AMZN +$62.30, TSLA " + MINUS + "$27.60",
        view.chart.getAccessibleContext().getAccessibleDescription());
    // Painting doesn't fail, with gains and losses.
    view.chart.setSize(600, 80);
    BufferedImage image = new BufferedImage(600, 80, BufferedImage.TYPE_INT_ARGB);
    view.chart.paint(image.getGraphics());
  }

  @Test
  void stateChange_fillsTheYearPicker() throws Exception {
    viewModel.setState(sample(null, null));
    flushSwingThread();

    assertEquals(3, view.yearBox.getItemCount());
    assertEquals(RealizedGainsView.ALL_TIME, view.yearBox.getItemAt(0));
    assertEquals("2026", view.yearBox.getItemAt(1));
    assertEquals("2025", view.yearBox.getItemAt(2));
    assertEquals(RealizedGainsView.ALL_TIME, view.yearBox.getSelectedItem());
  }

  @Test
  void loadedYear_isSelectedInThePicker() throws Exception {
    viewModel.setState(sample(null, 2025));
    flushSwingThread();

    assertEquals("2025", view.yearBox.getSelectedItem());
  }

  @Test
  void noSales_showsTheEmptyMessageAndHidesTheChart() throws Exception {
    viewModel.setState(new RealizedGainsState(true, 2020, List.of(2026), List.of(), List.of(),
        0, 0, 0, 0, BigDecimal.ZERO, 0, 0, 0, 0, "You didn't sell any shares in 2020.", null));
    flushSwingThread();

    assertEquals(0, view.table.getRowCount());
    assertEquals("You didn't sell any shares in 2020.", view.emptyLabel.getText());
    assertEquals("$0.00", view.netLabel.getText());
    assertEquals("0 sales", view.netCountLabel.getText());
    assertTrue(view.chart.getBars().isEmpty());
  }

  @Test
  void error_isShown() throws Exception {
    viewModel.setState(sample("Please log in to see your realized gains.", null));
    flushSwingThread();

    assertEquals("Please log in to see your realized gains.", view.messageLabel.getText());
    assertEquals(Theme.DOWN, view.messageLabel.getForeground());
  }

  @Test
  void logout_showsDashesAndGoesBackToAllTime() throws Exception {
    view.pickYear(2025);
    viewModel.setState(sample(null, 2025));
    flushSwingThread();

    viewModel.clearUserData();
    flushSwingThread();

    assertEquals(0, view.table.getRowCount());
    assertEquals("—", view.netLabel.getText());
    assertEquals(" ", view.netCountLabel.getText());
    assertEquals(1, view.yearBox.getItemCount());
    assertEquals(RealizedGainsView.ALL_TIME, view.yearBox.getSelectedItem());
    assertNull(view.wantedYear());
  }

  @Test
  void pickingYear_loadsThatYear() throws Exception {
    List<Integer> years = Collections.synchronizedList(new ArrayList<>());
    view.setController(new RealizedGainsController(input -> years.add(input.year())));
    viewModel.setState(sample(null, null));
    flushSwingThread();

    onSwingThread(() -> view.yearBox.setSelectedItem("2025"));
    view.lastLoad.get(5, TimeUnit.SECONDS);

    assertEquals(List.of(2025), years);
  }

  @Test
  void fillingThePicker_doesNotLoad() throws Exception {
    List<Integer> years = Collections.synchronizedList(new ArrayList<>());
    view.setController(new RealizedGainsController(input -> years.add(input.year())));

    viewModel.setState(sample(null, null));
    flushSwingThread();

    assertNull(view.lastLoad);
    assertTrue(years.isEmpty());
  }

  @Test
  void pickingYearWhileLoading_loadsItWhenTheFirstLoadEnds() throws Exception {
    CountDownLatch release = new CountDownLatch(1);
    List<Integer> years = Collections.synchronizedList(new ArrayList<>());
    view.setController(new RealizedGainsController(input -> {
      years.add(input.year());
      try {
        release.await(5, TimeUnit.SECONDS);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
    }));

    onSwingThread(view::open);
    var first = view.lastLoad;
    onSwingThread(() -> view.pickYear(2025));
    assertEquals(first, view.lastLoad);
    release.countDown();
    first.get(5, TimeUnit.SECONDS);
    waitUntil(() -> view.lastLoad != first);
    view.lastLoad.get(5, TimeUnit.SECONDS);

    assertEquals(2, years.size());
    assertNull(years.get(0));
    assertEquals(2025, years.get(1));
  }

  @Test
  void open_withNoController_doesNothing() throws Exception {
    onSwingThread(view::open);

    assertNull(view.lastLoad);
  }

  @Test
  void yearOf_readsThePickerChoice() {
    assertNull(RealizedGainsView.yearOf(RealizedGainsView.ALL_TIME));
    assertNull(RealizedGainsView.yearOf(null));
    assertEquals(2026, RealizedGainsView.yearOf("2026"));
  }

  @Test
  void count_singularAndPlural() {
    assertEquals("1 sale", RealizedGainsView.count(1));
    assertEquals("0 sales", RealizedGainsView.count(0));
  }

  @Test
  void emptyChart_paintsNothingWithoutFailing() {
    GainBarChart chart = new GainBarChart();
    chart.setSize(100, 40);
    chart.paint(new BufferedImage(100, 40, BufferedImage.TYPE_INT_ARGB).getGraphics());
    assertFalse(chart.getPreferredSize().height <= 0);
  }

  // ---- Helpers ----

  /** A TSLA loss and an AMZN gain from wireframe 10. */
  private static RealizedGainsState sample(String error, Integer year) {
    return new RealizedGainsState(true, year, List.of(2026, 2025),
        List.of(
            new RealizedGainsState.Row("Oct 24, 2026", "TSLA", 2, 51_020, 53_780, 990, -2_760,
                new BigDecimal("-5.13")),
            new RealizedGainsState.Row("Sep 18, 2026", "AMZN", 5, 92_050, 85_820, 0, 6_230,
                new BigDecimal("7.26"))),
        List.of(new RealizedGainsState.Bar("AMZN", 6_230),
            new RealizedGainsState.Bar("TSLA", -2_760)),
        143_070, 139_600, 990, 3_470, new BigDecimal("2.49"), 6_230, 1, -2_760, 1, null, error);
  }

  private static void waitUntil(java.util.function.BooleanSupplier condition) throws Exception {
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
    boolean[] met = {false};
    while (System.nanoTime() < deadline) {
      SwingUtilities.invokeAndWait(() -> met[0] = condition.getAsBoolean());
      if (met[0]) {
        return;
      }
      Thread.sleep(10);
    }
  }

  private static void onSwingThread(Runnable action) throws Exception {
    SwingUtilities.invokeAndWait(action);
  }

  private static void flushSwingThread() throws Exception {
    SwingUtilities.invokeAndWait(() -> { });
  }
}
