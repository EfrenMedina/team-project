package view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import interfaceadapter.ViewManagerModel;
import interfaceadapter.navigation.NavigationController;
import interfaceadapter.portfolio.PortfolioController;
import interfaceadapter.portfolio.PortfolioState;
import interfaceadapter.portfolio.PortfolioViewModel;
import interfaceadapter.watchlist.WatchlistController;
import interfaceadapter.watchlist.WatchlistState;
import interfaceadapter.watchlist.WatchlistViewModel;
import java.awt.Component;
import java.awt.Container;
import java.awt.event.KeyEvent;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;

class DashboardViewTest {

  private final WatchlistViewModel viewModel = new WatchlistViewModel();
  private final PortfolioViewModel portfolioViewModel = new PortfolioViewModel();
  private final List<String> opened = new ArrayList<>();
  private final List<String> calls = new ArrayList<>();
  private final DashboardView view = new DashboardView(
      new NavigationController(new ViewManagerModel()), viewModel, portfolioViewModel,
      opened::add, Runnable::run);

  // ---- Summary and holdings ----

  @Test
  void beforePortfolioLoads_showsDashesAndNoHoldings() {
    assertEquals("$—", view.investingLabel.getText());
    assertEquals("Today", view.todayLabel.getText());
    assertEquals("—", view.buyingPowerLabel.getText());
    assertTrue(view.holdingsEmptyLabel.isVisible());
    assertEquals(List.of(), view.holdingRowButtons);
  }

  @Test
  void loadedPortfolio_showsTotalTodayBuyingPowerAndHoldings() throws Exception {
    // Inputs: the wireframe's numbers, $10,190.45 in all with $941.75 of cash
    setPortfolio(wireframePortfolio());

    // Assertion
    assertEquals("$10,190.45", view.investingLabel.getText());
    assertEquals("+$100.50 (+1.00%) Today", view.todayLabel.getText());
    assertEquals(Theme.UP, view.todayLabel.getForeground());
    assertEquals("$941.75", view.buyingPowerLabel.getText());
    assertFalse(view.holdingsEmptyLabel.isVisible());
    assertEquals(2, view.holdingRowButtons.size());
    assertEquals(List.of("AAPL", "10 shares", "$232.14", "+1.12%"),
        labels(view.holdingRowButtons.get(0)));
    assertEquals(List.of("TSLA", "1 share", "$251.30", "−1.37%"),
        labels(view.holdingRowButtons.get(1)));
  }

  @Test
  void holdingWithoutPrice_showsDashAndNoChange() throws Exception {
    setPortfolio(portfolio(new PortfolioState.Row(
        "MSFT", 5, 40_000, null, 200_000, null, null, null)));

    assertEquals(List.of("MSFT", "5 shares", "—", " "), labels(view.holdingRowButtons.get(0)));
  }

  @Test
  void loadedWithNoHoldings_saysSo() throws Exception {
    setPortfolio(portfolio());

    assertTrue(view.holdingsEmptyLabel.isVisible());
    assertEquals("$100,000.00", view.investingLabel.getText());
  }

  @Test
  void clickHolding_opensStockDetailForItsTicker() throws Exception {
    setPortfolio(wireframePortfolio());

    SwingUtilities.invokeAndWait(() -> view.holdingRowButtons.get(1).doClick());

    assertEquals(List.of("TSLA"), opened);
  }

  @Test
  void refreshSummary_loadsThePortfolio() {
    view.setPortfolioController(new PortfolioController(() -> calls.add("portfolio")));

    view.refreshSummary();

    assertEquals(List.of("portfolio"), calls);
  }

  @Test
  void refreshSummary_noControllerYet_doesNothing() {
    view.refreshSummary();

    assertEquals(List.of(), calls);
  }

  @Test
  void loggedOut_goesBackToDashes() throws Exception {
    setPortfolio(wireframePortfolio());

    SwingUtilities.invokeAndWait(portfolioViewModel::clearUserData);

    assertEquals("$—", view.investingLabel.getText());
    assertEquals(List.of(), view.holdingRowButtons);
  }

  @Test
  void todayPercent_noStartValue_isLeftOut() {
    // Inputs: a change as big as the whole value, so the day started at nothing
    PortfolioState.Row row = new PortfolioState.Row(
        "NEW", 1, 100, 100L, 100, 100L, 0L, BigDecimal.ZERO);

    // Action / Assertion
    assertEquals(null, DashboardView.todayPercent(row));
  }

  @Test
  void emptyWatchlist_saysSo() {
    assertTrue(view.watchlistEmptyLabel.isVisible());
    assertEquals(List.of(), view.watchlistRowButtons);
  }

  @Test
  void state_withStocks_showsRowsWithPriceAndChange() throws Exception {
    setState(new WatchlistState(List.of(
        new WatchlistState.Row("AAPL", true, 19_000, 150, 0.79),
        new WatchlistState.Row("MSFT", false, 0, 0, 0)), null, null));

    assertFalse(view.watchlistEmptyLabel.isVisible());
    assertEquals(2, view.watchlistRowButtons.size());
    assertEquals(List.of("AAPL", "$190.00", "+0.79%"), labels(view.watchlistRowButtons.get(0)));
    assertEquals(List.of("MSFT", "—", " "), labels(view.watchlistRowButtons.get(1)));
  }

  @Test
  void newPrices_replaceTheOldOnes() throws Exception {
    setState(new WatchlistState(
        List.of(new WatchlistState.Row("AAPL", true, 19_000, 150, 0.79)), null, null));

    setState(new WatchlistState(
        List.of(new WatchlistState.Row("AAPL", true, 18_850, -150, -0.79)), null, null));

    assertEquals(List.of("AAPL", "$188.50", "−0.79%"), labels(view.watchlistRowButtons.get(0)));
  }

  @Test
  void clickRow_opensStockDetailForItsTicker() throws Exception {
    setState(new WatchlistState(
        List.of(new WatchlistState.Row("AAPL", true, 19_000, 0, 0)), null, null));

    SwingUtilities.invokeAndWait(() -> view.watchlistRowButtons.get(0).doClick());

    assertEquals(List.of("AAPL"), opened);
  }

  @Test
  void remove_sendsTheTickerToTheController() {
    view.setWatchlistController(controller());

    view.removeFromWatchlist("AAPL");

    assertEquals(List.of("remove AAPL"), calls);
  }

  @Test
  void deleteOnRow_removesThatStock() throws Exception {
    view.setWatchlistController(controller());
    setState(new WatchlistState(
        List.of(new WatchlistState.Row("AAPL", true, 19_000, 0, 0)), null, null));

    SwingUtilities.invokeAndWait(() -> {
      JButton row = view.watchlistRowButtons.get(0);
      Keys.press(row, JComponent.WHEN_FOCUSED, KeyStroke.getKeyStroke(KeyEvent.VK_DELETE, 0));
      Keys.press(row, JComponent.WHEN_FOCUSED,
          KeyStroke.getKeyStroke(KeyEvent.VK_BACK_SPACE, 0));
    });

    assertEquals(List.of("remove AAPL", "remove AAPL"), calls);
  }

  @Test
  void eachRow_hasItsRemoveMenu_soShiftF10OpensIt() throws Exception {
    setState(new WatchlistState(
        List.of(new WatchlistState.Row("AAPL", true, 19_000, 0, 0)), null, null));

    JPopupMenu menu = view.watchlistRowButtons.get(0).getComponentPopupMenu();

    assertEquals("Remove AAPL from watchlist", ((JMenuItem) menu.getComponent(0)).getText());
  }

  @Test
  void refresh_loadsTheList() {
    view.setWatchlistController(controller());

    view.refreshWatchlist();

    assertEquals(List.of("list"), calls);
  }

  @Test
  void refresh_noControllerYet_doesNothing() {
    view.refreshWatchlist();

    assertEquals(List.of(), calls);
  }

  @Test
  void error_isShownAboveTheList() throws Exception {
    setState(new WatchlistState(List.of(), null, "AAPL is already on your watchlist"));

    assertEquals("! AAPL is already on your watchlist", view.watchlistMessageLabel.getText());
  }

  private WatchlistController controller() {
    return new WatchlistController(
        input -> calls.add("add " + input.ticker()),
        input -> calls.add("remove " + input.ticker()),
        () -> calls.add("list"));
  }

  /** AAPL up $25.80 today on $2,295.60 at the start of the day; one TSLA down $3.49. */
  private static PortfolioState wireframePortfolio() {
    return new PortfolioState(true, List.of(
        new PortfolioState.Row("AAPL", 10, 20_000, 23_214L, 232_140, 2_580L, 32_140L,
            new BigDecimal("16.07")),
        new PortfolioState.Row("TSLA", 1, 26_000, 25_130L, 25_130, -349L, -870L,
            new BigDecimal("-3.35"))),
        94_175, 257_270, 31_270, new BigDecimal("13.84"), 10_050, new BigDecimal("1.00"),
        1_019_045, 19_045, new BigDecimal("1.90"), 0, null, null);
  }

  /** A loaded portfolio with $100,000 of cash and these holdings. */
  private static PortfolioState portfolio(PortfolioState.Row... rows) {
    return new PortfolioState(true, List.of(rows), 10_000_000, 0, 0, BigDecimal.ZERO, 0,
        BigDecimal.ZERO, 10_000_000, 0, BigDecimal.ZERO, 0, null, null);
  }

  private void setPortfolio(PortfolioState state) throws Exception {
    SwingUtilities.invokeAndWait(() -> portfolioViewModel.setState(state));
  }

  private void setState(WatchlistState state) throws Exception {
    SwingUtilities.invokeAndWait(() -> viewModel.setState(state));
  }

  private static List<String> labels(Component root) {
    List<String> found = new ArrayList<>();
    if (root instanceof JLabel label) {
      found.add(label.getText());
    }
    if (root instanceof Container container) {
      for (Component child : container.getComponents()) {
        found.addAll(labels(child));
      }
    }
    return found;
  }
}
