package app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import dataaccess.FakeStockDataGateway;
import dataaccess.InMemoryStockDataGateway;
import entity.FlatFeeCommission;
import entity.Money;
import entity.ZeroCommission;
import interfaceadapter.ViewNames;
import java.awt.Component;
import java.awt.Container;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.event.MouseEvent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import javax.swing.AbstractButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPasswordField;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import view.Sidebar;
import view.ui.Formatters;

/** Checks the app shell without opening a window, so it also runs on headless CI. */
class AppBuilderTest {

  private static final Set<String> ALL_SCREENS =
      Set.of(
          ViewNames.LOGIN,
          ViewNames.DASHBOARD,
          ViewNames.SEARCH,
          ViewNames.STOCK_DETAIL,
          ViewNames.TRADE_TICKET,
          ViewNames.PORTFOLIO,
          ViewNames.TRADE_HISTORY,
          ViewNames.REALIZED_GAINS);

  private static final String PASSWORD = "hunter222";

  private AppBuilder builder;

  @BeforeEach
  void setUp() {
    builder = withEveryFeature(new AppBuilder(new AppConfig(AppConfig.DataMode.FAKE)));
  }

  @Test
  void start_opensOnLogin() {
    builder.showFirstScreen();

    assertEquals(ViewNames.LOGIN, builder.getViewManagerModel().getState());
    assertTrue(card(ViewNames.LOGIN).isVisible());
  }

  @Test
  void clickingButtons_fromDashboard_reachesEveryScreenIncludingLogin() {
    // Login needs real credentials now, so explore from the first screen after it.
    navigateTo(ViewNames.DASHBOARD);
    Set<String> reached = new HashSet<>();
    Deque<String> toVisit = new ArrayDeque<>(List.of(ViewNames.DASHBOARD));
    while (!toVisit.isEmpty()) {
      String screen = toVisit.pop();
      if (!reached.add(screen)) {
        continue;
      }
      for (AbstractButton button : all(card(screen), AbstractButton.class)) {
        button.doClick(0);
        String next = builder.getViewManagerModel().getState();
        assertTrue(card(next).isVisible(), "'" + next + "' should be on show");
        toVisit.push(next);
      }
    }

    // The trade ticket opens from a loaded stock's Buy button, which stays off until a stock
    // loads; searchThenClickResult_opensStockDetail_andBuyOpensTheTicket covers that path.
    // Stock detail opens from a search result or a portfolio holding, which aren't buttons;
    // that test and signUpThenBuy_thenOpenPortfolio_showsTheHoldingAndCash cover those.
    Set<String> expected = new HashSet<>(ALL_SCREENS);
    expected.remove(ViewNames.TRADE_TICKET);
    expected.remove(ViewNames.STOCK_DETAIL);
    assertEquals(expected, reached);
  }

  @Test
  void searchThenClickResult_opensStockDetail_andBuyOpensTheTicket() throws Exception {
    onSwingThread(() -> navigateTo(ViewNames.SEARCH));

    // Search for AAPL; the fake gateway answers on the spot
    JTextField query = textFields(card(ViewNames.SEARCH)).get(0);
    onSwingThread(() -> {
      query.setText("AAPL");
      query.postActionEvent();
    });

    // Clicking the result opens Stock detail, which loads Apple in the background
    AbstractButton result = all(card(ViewNames.SEARCH), AbstractButton.class).stream()
        .filter(b -> b.getAccessibleContext().getAccessibleName() != null
            && b.getAccessibleContext().getAccessibleName().startsWith("AAPL,"))
        .findFirst()
        .orElseThrow();
    onSwingThread(result::doClick);
    assertEquals(ViewNames.STOCK_DETAIL, builder.getViewManagerModel().getState());
    waitForLabelStartingWith(card(ViewNames.STOCK_DETAIL), "Apple");

    // Buy opens the trade ticket with the ticker filled in
    AbstractButton buy = button(card(ViewNames.STOCK_DETAIL), "Buy AAPL");
    waitUntilEnabled(buy);
    onSwingThread(buy::doClick);
    assertEquals(ViewNames.TRADE_TICKET, builder.getViewManagerModel().getState());
    assertEquals("AAPL", textFields(card(ViewNames.TRADE_TICKET)).get(0).getText());
  }

  @Test
  void signUpLogOutLogIn_throughTheScreens_showsDashboardWithUsername() throws Exception {
    builder.showFirstScreen();

    // Sign up
    List<JTextField> usernames = textFields(card(ViewNames.LOGIN));
    List<JPasswordField> passwords = all(card(ViewNames.LOGIN), JPasswordField.class);
    onSwingThread(() -> {
      usernames.get(1).setText("alice");
      passwords.get(1).setText(PASSWORD);
      passwords.get(2).setText(PASSWORD);
      button(card(ViewNames.LOGIN), "Create account").doClick();
    });
    waitForScreen(ViewNames.DASHBOARD);
    assertTrue(hasLabel(card(ViewNames.DASHBOARD), "alice"));

    // Log out
    onSwingThread(() -> button(card(ViewNames.DASHBOARD), "Log out").doClick());
    waitForScreen(ViewNames.LOGIN);
    assertFalse(hasLabel(card(ViewNames.DASHBOARD), "alice"));

    // A wrong password stays on Login with the generic message
    onSwingThread(() -> {
      usernames.get(0).setText("alice");
      passwords.get(0).setText("wrong-password");
      lastButton(card(ViewNames.LOGIN), "Log in").doClick();
    });
    waitForLabel(card(ViewNames.LOGIN), "! Username or password is incorrect");
    assertEquals(ViewNames.LOGIN, builder.getViewManagerModel().getState());
    waitUntilEnabled(lastButton(card(ViewNames.LOGIN), "Log in"));

    // Log in
    onSwingThread(() -> {
      passwords.get(0).setText(PASSWORD);
      lastButton(card(ViewNames.LOGIN), "Log in").doClick();
    });
    waitForScreen(ViewNames.DASHBOARD);
    assertTrue(hasLabel(card(ViewNames.DASHBOARD), "alice"));
  }

  @Test
  void signUpThenBuy_throughTheTradeTicket_showsTheFilledOrder() throws Exception {
    builder.showFirstScreen();

    // Sign up, which logs the new user in with $100,000.00
    List<JTextField> usernames = textFields(card(ViewNames.LOGIN));
    List<JPasswordField> passwords = all(card(ViewNames.LOGIN), JPasswordField.class);
    onSwingThread(() -> {
      usernames.get(1).setText("bob");
      passwords.get(1).setText(PASSWORD);
      passwords.get(2).setText(PASSWORD);
      button(card(ViewNames.LOGIN), "Create account").doClick();
    });
    waitForScreen(ViewNames.DASHBOARD);

    // Open the ticket and buy 2 AAPL
    onSwingThread(() -> navigateTo(ViewNames.TRADE_TICKET));
    List<JTextField> ticketFields = textFields(card(ViewNames.TRADE_TICKET));
    onSwingThread(() -> {
      ticketFields.get(0).setText("AAPL");
      ticketFields.get(1).setText("2");
      button(card(ViewNames.TRADE_TICKET), "Buy").doClick();
    });

    // The success screen replaces the form
    waitForLabelStartingWith(card(ViewNames.TRADE_TICKET), "Bought 2 AAPL");
  }

  @Test
  void signUpThenBuy_thenOpenTradeHistory_showsTheTrade() throws Exception {
    builder.showFirstScreen();

    // Sign up, which logs the new user in
    List<JTextField> usernames = textFields(card(ViewNames.LOGIN));
    List<JPasswordField> passwords = all(card(ViewNames.LOGIN), JPasswordField.class);
    onSwingThread(() -> {
      usernames.get(1).setText("carol");
      passwords.get(1).setText(PASSWORD);
      passwords.get(2).setText(PASSWORD);
      button(card(ViewNames.LOGIN), "Create account").doClick();
    });
    waitForScreen(ViewNames.DASHBOARD);

    // Trade history starts empty
    onSwingThread(() -> navigateTo(ViewNames.TRADE_HISTORY));
    waitUntilEnabled(button(card(ViewNames.TRADE_HISTORY), "Apply"));
    assertTrue(hasLabel(card(ViewNames.TRADE_HISTORY), "No trades yet."));

    // Buy 2 AAPL on the trade ticket
    onSwingThread(() -> navigateTo(ViewNames.TRADE_TICKET));
    List<JTextField> ticketFields = textFields(card(ViewNames.TRADE_TICKET));
    onSwingThread(() -> {
      ticketFields.get(0).setText("AAPL");
      ticketFields.get(1).setText("2");
      button(card(ViewNames.TRADE_TICKET), "Buy").doClick();
    });
    waitForLabelStartingWith(card(ViewNames.TRADE_TICKET), "Bought 2 AAPL");

    // Opening Trade history again shows the trade
    onSwingThread(() -> navigateTo(ViewNames.TRADE_HISTORY));
    JTable table = all(card(ViewNames.TRADE_HISTORY), JTable.class).get(0);
    waitForRows(table, 1);
    assertEquals("AAPL", table.getValueAt(0, 1));
    assertEquals("Buy", table.getValueAt(0, 2));
    assertEquals(2L, table.getValueAt(0, 3));
  }

  @Test
  void signUpThenBuy_dashboardShowsTotalBuyingPowerAndTheHolding() throws Exception {
    builder.showFirstScreen();
    signUp("ivan");

    // Right after sign-up the Dashboard shows the $100,000.00 of cash
    Component dashboard = card(ViewNames.DASHBOARD);
    waitForLabelStartingWith(dashboard, "$100,000.00");
    assertTrue(hasLabel(dashboard, "No holdings yet."));

    // Buy 3 AAPL on the trade ticket
    onSwingThread(() -> navigateTo(ViewNames.TRADE_TICKET));
    List<JTextField> ticketFields = textFields(card(ViewNames.TRADE_TICKET));
    onSwingThread(() -> {
      ticketFields.get(0).setText("AAPL");
      ticketFields.get(1).setText("3");
      button(card(ViewNames.TRADE_TICKET), "Buy").doClick();
    });
    waitForLabelStartingWith(card(ViewNames.TRADE_TICKET), "Bought 3 AAPL");

    // Back on the Dashboard: the holding is listed, and the fee and shares came out of cash
    onSwingThread(() -> navigateTo(ViewNames.DASHBOARD));
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
    while (all(dashboard, AbstractButton.class).stream()
        .noneMatch(b -> "AAPL, 3 shares".equals(b.getAccessibleContext().getAccessibleName()))) {
      assertTrue(System.nanoTime() < deadline, "the AAPL holding never appeared");
      Thread.sleep(20);
      flushSwingThread();
    }
    JLabel noHoldings = all(dashboard, JLabel.class).stream()
        .filter(l -> "No holdings yet.".equals(l.getText())).findFirst().orElseThrow();
    assertFalse(noHoldings.isVisible());
    assertFalse(hasLabel(dashboard, "$100,000.00"));
    assertFalse(hasLabel(dashboard, "—"));
  }

  @Test
  void signUpThenBuy_thenOpenPortfolio_showsTheHoldingAndCash() throws Exception {
    builder.showFirstScreen();

    // Sign up, which logs the new user in with $100,000.00
    List<JTextField> usernames = textFields(card(ViewNames.LOGIN));
    List<JPasswordField> passwords = all(card(ViewNames.LOGIN), JPasswordField.class);
    onSwingThread(() -> {
      usernames.get(1).setText("dana");
      passwords.get(1).setText(PASSWORD);
      passwords.get(2).setText(PASSWORD);
      button(card(ViewNames.LOGIN), "Create account").doClick();
    });
    waitForScreen(ViewNames.DASHBOARD);

    // The portfolio starts with cash only
    onSwingThread(() -> navigateTo(ViewNames.PORTFOLIO));
    waitForLabel(card(ViewNames.PORTFOLIO), "$100,000.00");
    assertTrue(hasLabel(card(ViewNames.PORTFOLIO), "You don't own any stocks yet."));

    // Buy 3 AAPL on the trade ticket
    onSwingThread(() -> navigateTo(ViewNames.TRADE_TICKET));
    List<JTextField> ticketFields = textFields(card(ViewNames.TRADE_TICKET));
    onSwingThread(() -> {
      ticketFields.get(0).setText("AAPL");
      ticketFields.get(1).setText("3");
      button(card(ViewNames.TRADE_TICKET), "Buy").doClick();
    });
    waitForLabelStartingWith(card(ViewNames.TRADE_TICKET), "Bought 3 AAPL");

    // Opening the portfolio again shows the holding and a Total row
    onSwingThread(() -> navigateTo(ViewNames.PORTFOLIO));
    JTable table = all(card(ViewNames.PORTFOLIO), JTable.class).get(0);
    waitForRows(table, 2);
    assertEquals("AAPL", table.getValueAt(0, 0));
    assertEquals(3L, table.getValueAt(0, 1));
    assertEquals("Total", table.getValueAt(1, 0));
    waitForLabel(card(ViewNames.PORTFOLIO), "1 holding");
    // Bought today at today's price, so nothing was made or lost today
    waitForLabel(card(ViewNames.PORTFOLIO), "$0.00 (0.00%) Today");

    // Clicking the holding opens its Stock detail
    Rectangle cell = table.getCellRect(0, 0, true);
    onSwingThread(() -> table.dispatchEvent(new MouseEvent(table, MouseEvent.MOUSE_CLICKED,
        System.currentTimeMillis(), 0, cell.x + 1, cell.y + 1, 1, false)));
    assertEquals(ViewNames.STOCK_DETAIL, builder.getViewManagerModel().getState());
    waitForLabelStartingWith(card(ViewNames.STOCK_DETAIL), "Apple");
  }

  @Test
  void signUpBuyThenSell_throughTheTradeTicket_showsTheSaleAndBothTrades() throws Exception {
    builder.showFirstScreen();

    // Sign up, which logs the new user in with $100,000.00
    List<JTextField> usernames = textFields(card(ViewNames.LOGIN));
    List<JPasswordField> passwords = all(card(ViewNames.LOGIN), JPasswordField.class);
    onSwingThread(() -> {
      usernames.get(1).setText("erin");
      passwords.get(1).setText(PASSWORD);
      passwords.get(2).setText(PASSWORD);
      button(card(ViewNames.LOGIN), "Create account").doClick();
    });
    waitForScreen(ViewNames.DASHBOARD);

    // Buy 5 AAPL
    onSwingThread(() -> navigateTo(ViewNames.TRADE_TICKET));
    Component ticket = card(ViewNames.TRADE_TICKET);
    List<JTextField> ticketFields = textFields(ticket);
    onSwingThread(() -> {
      ticketFields.get(0).setText("AAPL");
      ticketFields.get(1).setText("5");
      button(ticket, "Buy").doClick();
    });
    waitForLabelStartingWith(ticket, "Bought 5 AAPL");

    // Switch the ticket to Sell, and try to sell more than is held
    onSwingThread(() -> {
      toggle(ticket, "Sell").doClick();
      ticketFields.get(1).setText("6");
      button(ticket, "Sell").doClick();
    });
    waitForLabel(ticket, "! You only own 5 shares of AAPL");
    waitUntilEnabled(button(ticket, "Sell"));

    // Trying the same sell again shows the error again (review on PR for SCRUM-38)
    onSwingThread(() -> {
      button(ticket, "Sell").doClick();
      // The click clears the old error, so the one below must be a new one
      assertFalse(hasLabel(ticket, "! You only own 5 shares of AAPL"));
    });
    waitForLabel(ticket, "! You only own 5 shares of AAPL");
    waitUntilEnabled(button(ticket, "Sell"));

    // Sell 2, which leaves 3
    onSwingThread(() -> {
      ticketFields.get(1).setText("2");
      button(ticket, "Sell").doClick();
    });
    waitForLabelStartingWith(ticket, "Sold 2 AAPL");
    // Same recorded price as the buy, so the result is the commissions: the sale's $4.95 plus
    // 2/5 of the buy's $4.95, as on the realized gains report
    assertTrue(hasLabel(ticket, "Realized loss"));
    assertTrue(hasLabel(ticket, Formatters.MINUS + "$6.93"));
    assertTrue(hasLabel(ticket, "3"));
    // The sale is charged the same $4.95 commission as the buy: its rows are Proceeds, the
    // amount, Commission, the fee
    List<String> texts = all(ticket, JLabel.class).stream().map(JLabel::getText).toList();
    int proceeds = texts.lastIndexOf("Proceeds");
    assertEquals("Commission", texts.get(proceeds + 2));
    assertEquals("$4.95", texts.get(proceeds + 3));

    // Trade history shows the buy and the sell
    onSwingThread(() -> navigateTo(ViewNames.TRADE_HISTORY));
    JTable table = all(card(ViewNames.TRADE_HISTORY), JTable.class).get(0);
    waitForRows(table, 2);
  }

  @Test
  void signUpBuyThenSell_thenOpenRealizedGains_showsTheSale() throws Exception {
    builder.showFirstScreen();
    signUp("gina");

    // Nothing sold yet
    onSwingThread(() -> navigateTo(ViewNames.REALIZED_GAINS));
    waitForLabel(card(ViewNames.REALIZED_GAINS), "0 sales");
    assertTrue(hasLabel(card(ViewNames.REALIZED_GAINS), "You haven't sold any shares yet."));

    // Buy 5 AAPL, then sell 2
    onSwingThread(() -> navigateTo(ViewNames.TRADE_TICKET));
    Component ticket = card(ViewNames.TRADE_TICKET);
    List<JTextField> ticketFields = textFields(ticket);
    onSwingThread(() -> {
      ticketFields.get(0).setText("AAPL");
      ticketFields.get(1).setText("5");
      button(ticket, "Buy").doClick();
    });
    waitForLabelStartingWith(ticket, "Bought 5 AAPL");
    onSwingThread(() -> {
      toggle(ticket, "Sell").doClick();
      ticketFields.get(1).setText("2");
      button(ticket, "Sell").doClick();
    });
    waitForLabelStartingWith(ticket, "Sold 2 AAPL");

    // The report lists the sale and a Total row
    onSwingThread(() -> navigateTo(ViewNames.REALIZED_GAINS));
    JTable table = all(card(ViewNames.REALIZED_GAINS), JTable.class).get(0);
    waitForRows(table, 2);
    assertEquals("AAPL", table.getValueAt(0, 1));
    assertEquals(2L, table.getValueAt(0, 2));
    // Bought and sold at the same recorded price, so the loss is the commissions: the sale's
    // $4.95 plus 2/5 of the purchase's $4.95
    assertEquals("$6.93", table.getValueAt(0, 5));
    assertEquals(Formatters.MINUS + "$6.93", table.getValueAt(0, 6));
    assertEquals("Total", table.getValueAt(1, 0));
    waitForLabel(card(ViewNames.REALIZED_GAINS), "1 sale");

    // Logging out clears it
    onSwingThread(() -> button(card(ViewNames.REALIZED_GAINS), "Log out").doClick());
    assertEquals(0, table.getRowCount());
  }

  @Test
  void newTradeShortcut_opensAnEmptyTicketOnBuy() throws Exception {
    builder.showFirstScreen();
    signUp("heidi");

    // Leave the ticket on Sell AAPL with shares typed in
    openAppleStockDetail();
    AbstractButton sell = button(card(ViewNames.STOCK_DETAIL), "Sell AAPL");
    waitUntilEnabled(sell);
    onSwingThread(sell::doClick);
    waitForScreen(ViewNames.TRADE_TICKET);
    Component ticket = card(ViewNames.TRADE_TICKET);
    List<JTextField> ticketFields = textFields(ticket);
    onSwingThread(() -> ticketFields.get(1).setText("3"));

    // Ctrl+T (Cmd+T on a Mac) from the Dashboard
    onSwingThread(() -> navigateTo(ViewNames.DASHBOARD));
    Sidebar sidebar = all(card(ViewNames.DASHBOARD), Sidebar.class).get(0);
    Object action = sidebar.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
        .get(Sidebar.TRADE_TICKET_SHORTCUT);
    onSwingThread(() -> sidebar.getActionMap().get(action)
        .actionPerformed(new ActionEvent(sidebar, ActionEvent.ACTION_PERFORMED, "")));

    // A new, empty order on the Buy side
    waitForScreen(ViewNames.TRADE_TICKET);
    assertTrue(hasLabel(ticket, "Buy shares"));
    assertEquals("", ticketFields.get(0).getText());
    assertEquals("", ticketFields.get(1).getText());
  }

  @Test
  void ticketSide_followsStockDetailButtonsAndResetsOnLogout() throws Exception {
    builder.showFirstScreen();
    signUp("frank");

    // Stock detail's Sell button opens the ticket on Sell
    openAppleStockDetail();
    AbstractButton sell = button(card(ViewNames.STOCK_DETAIL), "Sell AAPL");
    waitUntilEnabled(sell);
    onSwingThread(sell::doClick);
    waitForScreen(ViewNames.TRADE_TICKET);
    Component ticket = card(ViewNames.TRADE_TICKET);
    assertTrue(hasLabel(ticket, "Sell shares"));

    // Its Buy button opens the ticket on Buy again
    onSwingThread(() -> navigateTo(ViewNames.STOCK_DETAIL));
    AbstractButton buy = button(card(ViewNames.STOCK_DETAIL), "Buy AAPL");
    onSwingThread(buy::doClick);
    waitForScreen(ViewNames.TRADE_TICKET);
    assertTrue(hasLabel(ticket, "Buy shares"));
    assertTrue(toggle(ticket, "Buy").isSelected());

    // Leave it on Sell, log out, and the next user's ticket starts on Buy
    onSwingThread(() -> toggle(ticket, "Sell").doClick());
    assertTrue(hasLabel(ticket, "Sell shares"));
    onSwingThread(() -> button(ticket, "Log out").doClick());
    waitForScreen(ViewNames.LOGIN);
    signUp("grace");
    onSwingThread(() -> navigateTo(ViewNames.TRADE_TICKET));
    assertTrue(hasLabel(ticket, "Buy shares"));
    assertTrue(toggle(ticket, "Buy").isSelected());
  }

  /** Searches for AAPL and clicks the result, which opens Stock detail on Apple. */
  private void openAppleStockDetail() throws Exception {
    onSwingThread(() -> navigateTo(ViewNames.SEARCH));
    JTextField query = textFields(card(ViewNames.SEARCH)).get(0);
    onSwingThread(() -> {
      query.setText("AAPL");
      query.postActionEvent();
    });
    AbstractButton result = all(card(ViewNames.SEARCH), AbstractButton.class).stream()
        .filter(b -> b.getAccessibleContext().getAccessibleName() != null
            && b.getAccessibleContext().getAccessibleName().startsWith("AAPL,"))
        .findFirst()
        .orElseThrow();
    onSwingThread(result::doClick);
    waitForLabelStartingWith(card(ViewNames.STOCK_DETAIL), "Apple");
  }

  /** Signs up a new user through the login screen, which logs them in. */
  private void signUp(String username) throws Exception {
    List<JTextField> usernames = textFields(card(ViewNames.LOGIN));
    List<JPasswordField> passwords = all(card(ViewNames.LOGIN), JPasswordField.class);
    onSwingThread(() -> {
      usernames.get(1).setText(username);
      passwords.get(1).setText(PASSWORD);
      passwords.get(2).setText(PASSWORD);
      button(card(ViewNames.LOGIN), "Create account").doClick();
    });
    waitForScreen(ViewNames.DASHBOARD);
  }

  @Test
  void realMode_appReopened_keepsTheUserAndTheTrade(@TempDir Path folder) throws Exception {
    // Sign up and buy 2 AAPL, then close the app
    Path file = folder.resolve("papertrade.db");
    builder = withEveryFeature(new AppBuilder(new AppConfig(AppConfig.DataMode.REAL), file));
    builder.showFirstScreen();
    List<JTextField> usernames = textFields(card(ViewNames.LOGIN));
    List<JPasswordField> passwords = all(card(ViewNames.LOGIN), JPasswordField.class);
    onSwingThread(() -> {
      usernames.get(1).setText("dave");
      passwords.get(1).setText(PASSWORD);
      passwords.get(2).setText(PASSWORD);
      button(card(ViewNames.LOGIN), "Create account").doClick();
    });
    waitForScreen(ViewNames.DASHBOARD);
    onSwingThread(() -> navigateTo(ViewNames.TRADE_TICKET));
    List<JTextField> ticketFields = textFields(card(ViewNames.TRADE_TICKET));
    onSwingThread(() -> {
      ticketFields.get(0).setText("AAPL");
      ticketFields.get(1).setText("2");
      button(card(ViewNames.TRADE_TICKET), "Buy").doClick();
    });
    waitForLabelStartingWith(card(ViewNames.TRADE_TICKET), "Bought 2 AAPL");
    builder.close();

    // Open it again and log in
    builder = withEveryFeature(new AppBuilder(new AppConfig(AppConfig.DataMode.REAL), file));
    builder.showFirstScreen();
    List<JTextField> newUsernames = textFields(card(ViewNames.LOGIN));
    List<JPasswordField> newPasswords = all(card(ViewNames.LOGIN), JPasswordField.class);
    onSwingThread(() -> {
      newUsernames.get(0).setText("DAVE");
      newPasswords.get(0).setText(PASSWORD);
      lastButton(card(ViewNames.LOGIN), "Log in").doClick();
    });
    waitForScreen(ViewNames.DASHBOARD);

    // The trade is still in the history
    onSwingThread(() -> navigateTo(ViewNames.TRADE_HISTORY));
    JTable table = all(card(ViewNames.TRADE_HISTORY), JTable.class).get(0);
    waitForRows(table, 1);
    assertEquals("AAPL", table.getValueAt(0, 1));
    assertEquals("Buy", table.getValueAt(0, 2));
    assertEquals(2L, table.getValueAt(0, 3));
    builder.close();
  }

  @Test
  void realMode_appReopened_keepsTheWatchlist(@TempDir Path folder) throws Exception {
    // Sign up and add AAPL from Stock detail, then close the app
    Path file = folder.resolve("papertrade.db");
    builder = withEveryFeature(new AppBuilder(new AppConfig(AppConfig.DataMode.REAL), file));
    builder.showFirstScreen();
    List<JTextField> usernames = textFields(card(ViewNames.LOGIN));
    List<JPasswordField> passwords = all(card(ViewNames.LOGIN), JPasswordField.class);
    onSwingThread(() -> {
      usernames.get(1).setText("erin");
      passwords.get(1).setText(PASSWORD);
      passwords.get(2).setText(PASSWORD);
      button(card(ViewNames.LOGIN), "Create account").doClick();
    });
    waitForScreen(ViewNames.DASHBOARD);
    openAaplInStockDetail();
    AbstractButton addToWatchlist = button(card(ViewNames.STOCK_DETAIL), "Add to watchlist");
    waitUntilEnabled(addToWatchlist);
    onSwingThread(addToWatchlist::doClick);
    waitForButtonText(addToWatchlist, "Remove from watchlist");

    // The Dashboard lists it, and a click on the row opens Stock detail
    onSwingThread(() -> navigateTo(ViewNames.DASHBOARD));
    AbstractButton row = waitForWatchlistRow("AAPL");
    onSwingThread(row::doClick);
    assertEquals(ViewNames.STOCK_DETAIL, builder.getViewManagerModel().getState());
    builder.close();

    // Open it again and log in: the watchlist is still there
    builder = withEveryFeature(new AppBuilder(new AppConfig(AppConfig.DataMode.REAL), file));
    builder.showFirstScreen();
    List<JTextField> newUsernames = textFields(card(ViewNames.LOGIN));
    List<JPasswordField> newPasswords = all(card(ViewNames.LOGIN), JPasswordField.class);
    onSwingThread(() -> {
      newUsernames.get(0).setText("erin");
      newPasswords.get(0).setText(PASSWORD);
      lastButton(card(ViewNames.LOGIN), "Log in").doClick();
    });
    waitForScreen(ViewNames.DASHBOARD);
    waitForWatchlistRow("AAPL");
    builder.close();
  }

  @Test
  void refreshPrices_onDashboard_loadsTheWatchlistAgain() throws Exception {
    // Sign up and add AAPL
    builder.showFirstScreen();
    List<JTextField> usernames = textFields(card(ViewNames.LOGIN));
    List<JPasswordField> passwords = all(card(ViewNames.LOGIN), JPasswordField.class);
    onSwingThread(() -> {
      usernames.get(1).setText("frank");
      passwords.get(1).setText(PASSWORD);
      passwords.get(2).setText(PASSWORD);
      button(card(ViewNames.LOGIN), "Create account").doClick();
    });
    waitForScreen(ViewNames.DASHBOARD);
    openAaplInStockDetail();
    AbstractButton addToWatchlist = button(card(ViewNames.STOCK_DETAIL), "Add to watchlist");
    waitUntilEnabled(addToWatchlist);
    onSwingThread(addToWatchlist::doClick);
    waitForButtonText(addToWatchlist, "Remove from watchlist");
    onSwingThread(() -> navigateTo(ViewNames.DASHBOARD));
    waitForWatchlistRow("AAPL");

    // The refresh's message stays, and the row comes back with its price
    onSwingThread(builder::refreshPrices);
    waitForWatchlistRow("AAPL");
    waitForLabel(card(ViewNames.DASHBOARD), "Added AAPL to your watchlist");
  }

  @Test
  void fakeMode_withDatabaseFile_createsNoDatabase(@TempDir Path folder) {
    Path file = folder.resolve("papertrade.db");

    new AppBuilder(new AppConfig(AppConfig.DataMode.FAKE), file).close();

    assertFalse(Files.exists(file));
  }

  // ---- Stock data source ----

  @Test
  void realModeWithKeys_usesTheLiveServices(@TempDir Path folder) {
    AppBuilder app = new AppBuilder(
        new AppConfig(AppConfig.DataMode.REAL, "fh", "td"), folder.resolve("papertrade.db"));

    assertInstanceOf(InMemoryStockDataGateway.class, app.getStockData());
    app.close();
  }

  @Test
  void realModeWithoutKeys_usesTheRecordedData(@TempDir Path folder) {
    AppBuilder app = new AppBuilder(
        new AppConfig(AppConfig.DataMode.REAL, "fh", ""), folder.resolve("papertrade.db"));

    assertInstanceOf(FakeStockDataGateway.class, app.getStockData());
    app.close();
  }

  @Test
  void fakeModeWithKeys_usesTheRecordedData(@TempDir Path folder) {
    AppBuilder app = new AppBuilder(
        new AppConfig(AppConfig.DataMode.FAKE, "fh", "td"), folder.resolve("papertrade.db"));

    assertInstanceOf(FakeStockDataGateway.class, app.getStockData());
    app.close();
  }

  // ---- Commission ----

  @Test
  void defaultConfig_chargesTheDefaultFlatFee(@TempDir Path folder) {
    AppBuilder app = new AppBuilder(
        new AppConfig(AppConfig.DataMode.FAKE), folder.resolve("papertrade.db"));

    assertInstanceOf(FlatFeeCommission.class, app.getCommissionPolicy());
    assertEquals(Money.of("4.95"), app.getCommissionPolicy().commissionFor(1, Money.of("100")));
    app.close();
  }

  @Test
  void configuredFee_chargesThatFee(@TempDir Path folder) {
    AppBuilder app = new AppBuilder(
        new AppConfig(AppConfig.DataMode.FAKE, "", "", Money.of("9.99")),
        folder.resolve("papertrade.db"));

    assertEquals(Money.of("9.99"), app.getCommissionPolicy().commissionFor(1, Money.of("100")));
    app.close();
  }

  @Test
  void zeroFee_usesNoCommission(@TempDir Path folder) {
    AppBuilder app = new AppBuilder(
        new AppConfig(AppConfig.DataMode.FAKE, "", "", Money.ZERO),
        folder.resolve("papertrade.db"));

    assertInstanceOf(ZeroCommission.class, app.getCommissionPolicy());
    app.close();
  }

  // ---- Helpers ----

  static AppBuilder withEveryFeature(AppBuilder builder) {
    return builder
        .addLoginView()
        .addDashboardView()
        .addSearchView()
        .addStockDetailView()
        .addTradeTicketView()
        .addPortfolioView()
        .addTradeHistoryView()
        .addRealizedGainsView()
        .addSearchUseCase()
        .addViewStockUseCase()
        .addSignupUseCase()
        .addLoginUseCase()
        .addBuyUseCase()
        .addSellUseCase()
        .addTradeHistoryUseCase()
        .addPortfolioUseCase()
        .addRealizedGainsUseCase()
        .addWatchlistUseCase()
        .addLogoutUseCase();
  }

  private void navigateTo(String viewName) {
    builder.getViewManagerModel().setState(viewName);
    builder.getViewManagerModel().firePropertyChanged();
  }

  private Component card(String viewName) {
    for (Component c : builder.getCardPanel().getComponents()) {
      if (viewName.equals(c.getName())) {
        return c;
      }
    }
    return fail("no card named '" + viewName + "'");
  }

  /** Waits for a background login or sign-up to switch to a screen. */
  private void waitForScreen(String viewName) throws Exception {
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
    while (!viewName.equals(builder.getViewManagerModel().getState())
        && System.nanoTime() < deadline) {
      Thread.sleep(20);
    }
    flushSwingThread();
    assertEquals(viewName, builder.getViewManagerModel().getState());
    assertTrue(card(viewName).isVisible());
  }

  /** Searches for AAPL and opens it in Stock detail. */
  private void openAaplInStockDetail() throws Exception {
    onSwingThread(() -> navigateTo(ViewNames.SEARCH));
    JTextField query = textFields(card(ViewNames.SEARCH)).get(0);
    onSwingThread(() -> {
      query.setText("AAPL");
      query.postActionEvent();
    });
    AbstractButton result = all(card(ViewNames.SEARCH), AbstractButton.class).stream()
        .filter(b -> b.getAccessibleContext().getAccessibleName() != null
            && b.getAccessibleContext().getAccessibleName().startsWith("AAPL,"))
        .findFirst()
        .orElseThrow();
    onSwingThread(result::doClick);
    waitForLabelStartingWith(card(ViewNames.STOCK_DETAIL), "Apple");
  }

  /** Waits for the Dashboard's watchlist to show a row for a ticker, and returns it. */
  private AbstractButton waitForWatchlistRow(String ticker) throws Exception {
    String name = ticker + ", watchlist";
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
    while (System.nanoTime() < deadline) {
      flushSwingThread();
      List<AbstractButton> rows = all(card(ViewNames.DASHBOARD), AbstractButton.class).stream()
          .filter(b -> name.equals(b.getAccessibleContext().getAccessibleName()))
          .toList();
      if (!rows.isEmpty()) {
        return rows.get(0);
      }
      Thread.sleep(20);
    }
    return fail("no watchlist row for " + ticker);
  }

  /** Waits for a button's text to change after a background request. */
  private static void waitForButtonText(AbstractButton button, String text) throws Exception {
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
    while (!text.equals(button.getText()) && System.nanoTime() < deadline) {
      Thread.sleep(20);
      flushSwingThread();
    }
    assertEquals(text, button.getText());
  }

  /** Waits for a background attempt to show a message. */
  private static void waitForLabel(Component root, String text) throws Exception {
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
    while (System.nanoTime() < deadline) {
      flushSwingThread();
      if (hasLabel(root, text)) {
        return;
      }
      Thread.sleep(20);
    }
    fail("'" + text + "' never appeared");
  }

  /** Waits for a background attempt to show a message that starts with some text. */
  private static void waitForLabelStartingWith(Component root, String prefix) throws Exception {
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
    while (System.nanoTime() < deadline) {
      flushSwingThread();
      if (all(root, JLabel.class).stream().anyMatch(l -> l.getText().startsWith(prefix))) {
        return;
      }
      Thread.sleep(20);
    }
    fail("no label starting with '" + prefix + "' appeared");
  }

  /** Waits for a form's button to come back after its background attempt finishes. */
  private static void waitUntilEnabled(AbstractButton button) throws Exception {
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
    while (!button.isEnabled() && System.nanoTime() < deadline) {
      Thread.sleep(20);
    }
    flushSwingThread();
    assertTrue(button.isEnabled());
  }

  /** Waits for a background load to fill a table. */
  private static void waitForRows(JTable table, int rows) throws Exception {
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
    while (System.nanoTime() < deadline) {
      flushSwingThread();
      if (table.getRowCount() == rows) {
        return;
      }
      Thread.sleep(20);
    }
    assertEquals(rows, table.getRowCount());
  }

  private static boolean hasLabel(Component root, String text) {
    return all(root, JLabel.class).stream().anyMatch(label -> text.equals(label.getText()));
  }

  /**
   * The first button with this text. Toggle buttons are skipped, because the trade ticket's
   * Buy/Sell toggle has the same text as its Buy and Sell buttons.
   */
  private static AbstractButton button(Component root, String text) {
    return all(root, AbstractButton.class).stream()
        .filter(b -> !(b instanceof JToggleButton))
        .filter(b -> text.equals(b.getText()))
        .findFirst()
        .orElseThrow();
  }

  private static AbstractButton toggle(Component root, String text) {
    return all(root, JToggleButton.class).stream()
        .filter(b -> text.equals(b.getText()))
        .findFirst()
        .orElseThrow();
  }

  /** The last button with this text; "Log in" is both a tab and, later, the form's button. */
  private static AbstractButton lastButton(Component root, String text) {
    List<AbstractButton> matches = all(root, AbstractButton.class).stream()
        .filter(b -> text.equals(b.getText()))
        .toList();
    return matches.get(matches.size() - 1);
  }

  /** Text fields that aren't password fields: the Log-in username, then the Sign-up one. */
  private static List<JTextField> textFields(Component root) {
    return all(root, JTextField.class).stream()
        .filter(field -> !(field instanceof JPasswordField))
        .toList();
  }

  private static <T> List<T> all(Component root, Class<T> type) {
    List<T> found = new ArrayList<>();
    if (type.isInstance(root)) {
      found.add(type.cast(root));
    }
    if (root instanceof Container container && !(root instanceof AbstractButton)) {
      for (Component child : container.getComponents()) {
        found.addAll(all(child, type));
      }
    }
    return found;
  }

  private static void onSwingThread(Runnable action) throws Exception {
    SwingUtilities.invokeAndWait(action);
  }

  private static void flushSwingThread() throws Exception {
    SwingUtilities.invokeAndWait(() -> { });
  }
}
