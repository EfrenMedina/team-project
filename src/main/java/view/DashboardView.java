package view;

import interfaceadapter.ViewNames;
import interfaceadapter.navigation.NavigationController;
import interfaceadapter.portfolio.PortfolioController;
import interfaceadapter.portfolio.PortfolioState;
import interfaceadapter.portfolio.PortfolioViewModel;
import interfaceadapter.watchlist.WatchlistController;
import interfaceadapter.watchlist.WatchlistState;
import interfaceadapter.watchlist.WatchlistViewModel;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.border.AbstractBorder;
import view.ui.Formatters;

/**
 * Content of the home screen after login (wireframe 02): total value, buying power and
 * shortcuts on the left, and the Stocks and Watchlist card on the right.
 *
 * <p>The total value ("Investing"), today's change, the buying power (cash) and the Stocks list
 * come from the portfolio use case (US-07), which the Dashboard asks for each time it opens. It
 * shares the Portfolio screen's view model, so both always show the same numbers.
 *
 * <p>The watchlist (US-09) shows each followed stock with its latest price and today's change.
 * Clicking a row opens Stock detail, and right-clicking it offers to remove the stock. The
 * list is loaded each time the Dashboard opens and again on every price refresh.
 */
public class DashboardView extends JPanel {

  private static final String REMOVE_FROM_WATCHLIST = "removeFromWatchlist";

  private static final String NO_DATA = "—";

  /** Shown when the watchlist has no stocks. */
  static final String EMPTY_TEXT = "Your watchlist is empty.";

  /** Shown in the Stocks list when the user owns no stocks. */
  static final String NO_HOLDINGS_TEXT = "No holdings yet.";

  final JLabel investingLabel = Theme.hero("$" + NO_DATA);
  final JLabel todayLabel = Theme.small("Today");
  final JLabel buyingPowerLabel = Theme.bodyBold(NO_DATA);
  final JLabel holdingsEmptyLabel = Theme.small(NO_HOLDINGS_TEXT);
  final JPanel holdingsRows = column();

  /** One button per holding, in order, so tests can click them. */
  final List<JButton> holdingRowButtons = new ArrayList<>();

  final JLabel watchlistEmptyLabel = Theme.small(EMPTY_TEXT);
  final JLabel watchlistMessageLabel = Theme.label(" ", 13, false, Theme.MUTED);
  final JPanel watchlistRows = column();

  /** One button per watchlist row, in order, so tests can click them. */
  final List<JButton> watchlistRowButtons = new ArrayList<>();

  private final Consumer<String> openStock;
  private final Executor useCaseExecutor;

  /** Where watchlist requests go; set by the app once the use cases are built. */
  private WatchlistController watchlistController;

  /** Where portfolio requests go; set by the app once the use cases are built. */
  private PortfolioController portfolioController;

  /**
   * Builds the dashboard content with an empty watchlist that is never filled, for screens
   * and tests that don't need it.
   *
   * @param navigation used to switch screens when a shortcut is clicked
   */
  public DashboardView(NavigationController navigation) {
    this(navigation, new WatchlistViewModel(), new PortfolioViewModel(), ticker -> { },
        Runnable::run);
  }

  /**
   * Builds the dashboard content and starts listening to the watchlist.
   *
   * @param navigation used to switch screens when a shortcut is clicked
   * @param watchlistViewModel the watchlist's state
   * @param portfolioViewModel the portfolio's state, shared with the Portfolio screen
   * @param openStock opens Stock detail for a ticker, for a clicked holding or watchlist row
   * @param useCaseExecutor runs the watchlist and portfolio requests
   * @throws NullPointerException if any argument is null
   */
  public DashboardView(
      NavigationController navigation,
      WatchlistViewModel watchlistViewModel,
      PortfolioViewModel portfolioViewModel,
      Consumer<String> openStock,
      Executor useCaseExecutor) {
    super(new BorderLayout());
    Objects.requireNonNull(navigation, "navigation");
    Objects.requireNonNull(watchlistViewModel, "watchlistViewModel");
    Objects.requireNonNull(portfolioViewModel, "portfolioViewModel");
    this.openStock = Objects.requireNonNull(openStock, "openStock");
    this.useCaseExecutor = Objects.requireNonNull(useCaseExecutor, "useCaseExecutor");
    setBackground(Theme.BACKGROUND);
    add(mainColumn(navigation), BorderLayout.CENTER);
    add(sideCard(navigation), BorderLayout.EAST);

    watchlistViewModel.addPropertyChangeListener(event -> {
      if (WatchlistViewModel.STATE_PROPERTY.equals(event.getPropertyName())) {
        WatchlistState state = (WatchlistState) event.getNewValue();
        if (SwingUtilities.isEventDispatchThread()) {
          showWatchlist(state);
        } else {
          SwingUtilities.invokeLater(() -> showWatchlist(state));
        }
      }
    });
    showWatchlist(watchlistViewModel.getState());

    portfolioViewModel.addPropertyChangeListener(event -> {
      if (PortfolioViewModel.STATE_PROPERTY.equals(event.getPropertyName())) {
        PortfolioState state = (PortfolioState) event.getNewValue();
        if (SwingUtilities.isEventDispatchThread()) {
          showSummary(state);
        } else {
          SwingUtilities.invokeLater(() -> showSummary(state));
        }
      }
    });
    showSummary(portfolioViewModel.getState());
  }

  /**
   * Sets where portfolio requests go. The app calls this once, after building the use cases.
   *
   * @param portfolioController the controller to call
   */
  public void setPortfolioController(PortfolioController portfolioController) {
    this.portfolioController = portfolioController;
  }

  /** Loads the total value, today's change, buying power and holdings. */
  public void refreshSummary() {
    PortfolioController controller = portfolioController;
    if (controller != null) {
      useCaseExecutor.execute(controller::execute);
    }
  }

  /**
   * Sets where watchlist requests go. The app calls this once, after building the use cases.
   *
   * @param watchlistController the controller to call
   */
  public void setWatchlistController(WatchlistController watchlistController) {
    this.watchlistController = watchlistController;
  }

  /** Loads the watchlist with current prices, in the background. Also used by the refresh. */
  public void refreshWatchlist() {
    WatchlistController controller = watchlistController;
    if (controller != null) {
      useCaseExecutor.execute(controller::refresh);
    }
  }

  /**
   * Removes a stock from the watchlist, in the background, as the row's right-click menu
   * does.
   *
   * @param ticker the stock to remove
   */
  void removeFromWatchlist(String ticker) {
    WatchlistController controller = watchlistController;
    if (controller != null) {
      useCaseExecutor.execute(() -> controller.remove(ticker));
    }
  }

  // ---- Summary and holdings ----

  /**
   * Shows the portfolio's numbers: dashes until it has loaded, as before the first load and
   * after logout.
   *
   * @param state the portfolio's state
   */
  private void showSummary(PortfolioState state) {
    holdingsRows.removeAll();
    holdingRowButtons.clear();
    if (!state.loaded()) {
      investingLabel.setText("$" + NO_DATA);
      todayLabel.setText("Today");
      todayLabel.setForeground(Theme.MUTED);
      buyingPowerLabel.setText(NO_DATA);
    } else {
      investingLabel.setText(Formatters.money(state.totalValueCents()));
      todayLabel.setText(Formatters.signedMoney(state.todayCents()) + " ("
          + PortfolioView.signedPercent(state.todayPercent()) + ") Today");
      todayLabel.setForeground(colourOf(state.todayCents()));
      buyingPowerLabel.setText(Formatters.money(state.cashCents()));
      for (PortfolioState.Row row : state.rows()) {
        JButton button = holdingRow(row);
        holdingRowButtons.add(button);
        holdingsRows.add(button);
      }
    }
    holdingsEmptyLabel.setVisible(holdingRowButtons.isEmpty());
    holdingsRows.revalidate();
    holdingsRows.repaint();
  }

  /** A clickable holding: ticker and share count on the left, price and today's move right. */
  private JButton holdingRow(PortfolioState.Row row) {
    JPanel left = new JPanel(new BorderLayout());
    left.setOpaque(false);
    left.add(Theme.bodyBold(row.ticker()), BorderLayout.NORTH);
    left.add(Theme.small(shares(row.quantity())), BorderLayout.SOUTH);

    String percent = todayPercent(row);
    JLabel price = Theme.bodyBold(
        row.priceCents() == null ? NO_DATA : Formatters.money(row.priceCents()));
    JLabel change = Theme.label(percent == null ? " " : percent, 13, false,
        colourOf(row.todayCents() == null ? 0 : row.todayCents()));
    JPanel right = new JPanel(new BorderLayout());
    right.setOpaque(false);
    price.setHorizontalAlignment(JLabel.RIGHT);
    change.setHorizontalAlignment(JLabel.RIGHT);
    right.add(price, BorderLayout.NORTH);
    right.add(change, BorderLayout.SOUTH);

    JPanel content = new JPanel(new BorderLayout());
    content.setOpaque(false);
    content.add(left, BorderLayout.WEST);
    content.add(right, BorderLayout.EAST);

    JButton button = Theme.flatButton("", false);
    button.setBackground(Theme.SURFACE);
    button.setLayout(new BorderLayout());
    button.setMargin(new Insets(8, 0, 8, 0));
    button.add(content);
    button.getAccessibleContext().setAccessibleName(
        row.ticker() + ", " + shares(row.quantity()));
    button.setToolTipText("Open " + row.ticker());
    button.addActionListener(e -> openStock.accept(row.ticker()));
    button.setAlignmentX(LEFT_ALIGNMENT);
    button.setMaximumSize(new Dimension(Integer.MAX_VALUE, 52));
    return button;
  }

  /**
   * Today's move as a percentage of what the holding was worth at the start of the day, the
   * same way the portfolio's total "Today" percentage is worked out.
   *
   * @return the signed percentage, or null if the price or the day's start value is missing
   */
  static String todayPercent(PortfolioState.Row row) {
    if (row.todayCents() == null) {
      return null;
    }
    long startOfDay = row.marketValueCents() - row.todayCents();
    if (startOfDay <= 0) {
      return null;
    }
    BigDecimal percent = BigDecimal.valueOf(row.todayCents() * 100L)
        .divide(BigDecimal.valueOf(startOfDay), 2, RoundingMode.HALF_EVEN);
    return PortfolioView.signedPercent(percent);
  }

  private static String shares(long quantity) {
    return quantity + (quantity == 1 ? " share" : " shares");
  }

  /** Green for a gain, red for a loss, and grey for no change. */
  private static Color colourOf(long cents) {
    return cents > 0 ? Theme.UP : cents < 0 ? Theme.DOWN : Theme.MUTED;
  }

  // ---- Watchlist ----

  private void showWatchlist(WatchlistState state) {
    watchlistRows.removeAll();
    watchlistRowButtons.clear();
    for (WatchlistState.Row row : state.rows()) {
      JButton button = watchlistRow(row);
      watchlistRowButtons.add(button);
      watchlistRows.add(button);
    }
    watchlistEmptyLabel.setVisible(state.rows().isEmpty());
    if (state.error() != null) {
      watchlistMessageLabel.setForeground(Theme.DOWN);
      watchlistMessageLabel.setText("! " + state.error());
    } else {
      watchlistMessageLabel.setForeground(Theme.MUTED);
      watchlistMessageLabel.setText(state.message() == null ? " " : state.message());
    }
    watchlistRows.revalidate();
    watchlistRows.repaint();
  }

  /** A clickable row: ticker on the left, price and today's change on the right. */
  private JButton watchlistRow(WatchlistState.Row row) {
    JLabel price = Theme.bodyBold(row.priced() ? Formatters.money(row.priceCents()) : NO_DATA);
    JLabel change = Theme.label(
        row.priced() ? Formatters.percent(row.changePercent() / 100) : " ", 13, false,
        row.changeCents() < 0 ? Theme.DOWN : Theme.UP);
    JPanel right = new JPanel(new BorderLayout());
    right.setOpaque(false);
    price.setHorizontalAlignment(JLabel.RIGHT);
    change.setHorizontalAlignment(JLabel.RIGHT);
    right.add(price, BorderLayout.NORTH);
    right.add(change, BorderLayout.SOUTH);

    JPanel content = new JPanel(new BorderLayout());
    content.setOpaque(false);
    content.add(Theme.bodyBold(row.ticker()), BorderLayout.WEST);
    content.add(right, BorderLayout.EAST);

    JButton button = Theme.flatButton("", false);
    button.setBackground(Theme.SURFACE);
    button.setLayout(new BorderLayout());
    button.setMargin(new Insets(8, 0, 8, 0));
    button.add(content);
    button.getAccessibleContext().setAccessibleName(row.ticker() + ", watchlist");
    button.setToolTipText(
        "Open " + row.ticker() + ". Press Delete or right-click to remove it.");
    button.addActionListener(e -> openStock.accept(row.ticker()));

    JPopupMenu menu = new JPopupMenu();
    JMenuItem remove = new JMenuItem("Remove " + row.ticker() + " from watchlist");
    remove.addActionListener(e -> removeFromWatchlist(row.ticker()));
    menu.add(remove);
    // Swing opens it on a right-click, and from the keyboard with Shift+F10 or the menu key
    button.setComponentPopupMenu(menu);
    // Delete (or Backspace, the Mac's delete key) removes the stock without the menu
    for (int key : new int[] {KeyEvent.VK_DELETE, KeyEvent.VK_BACK_SPACE}) {
      button.getInputMap(JComponent.WHEN_FOCUSED)
          .put(KeyStroke.getKeyStroke(key, 0), REMOVE_FROM_WATCHLIST);
    }
    button.getActionMap().put(REMOVE_FROM_WATCHLIST, new AbstractAction() {
      @Override
      public void actionPerformed(ActionEvent e) {
        removeFromWatchlist(row.ticker());
      }
    });

    button.setAlignmentX(LEFT_ALIGNMENT);
    button.setMaximumSize(new Dimension(Integer.MAX_VALUE, 52));
    return button;
  }

  // ---- Layout ----

  private JComponent mainColumn(NavigationController navigation) {
    JPanel column = column();
    column.setBorder(BorderFactory.createEmptyBorder(48, 40, 24, 40));
    column.add(Theme.small("Investing"));
    column.add(Box.createVerticalStrut(4));
    column.add(investingLabel);
    column.add(Box.createVerticalStrut(4));
    column.add(todayLabel);
    column.add(Box.createVerticalStrut(32));
    column.add(divider());
    column.add(row("Buying power", buyingPowerLabel, null, navigation));
    column.add(divider());
    column.add(row("Last trade", Theme.bodyBold("›"), ViewNames.TRADE_HISTORY, navigation));
    return column;
  }

  /** A full-width row; clickable when {@code target} is not null. */
  private static JComponent row(
      String label, JLabel value, String target, NavigationController navigation) {
    JPanel content = new JPanel(new BorderLayout());
    content.setOpaque(false);
    content.add(Theme.body(label), BorderLayout.WEST);
    content.add(value, BorderLayout.EAST);

    JComponent row;
    if (target == null) {
      row = content;
      row.setBorder(BorderFactory.createEmptyBorder(18, 0, 18, 0));
    } else {
      JButton button = Theme.flatButton("", false);
      button.setBackground(Theme.BACKGROUND);
      button.setLayout(new BorderLayout());
      button.setMargin(new Insets(18, 0, 18, 0));
      button.add(content);
      button.getAccessibleContext().setAccessibleName(label);
      button.addActionListener(e -> navigation.navigateTo(target));
      row = button;
    }
    row.setAlignmentX(LEFT_ALIGNMENT);
    row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 56));
    row.setPreferredSize(new Dimension(0, 56));
    return row;
  }

  private JComponent sideCard(NavigationController navigation) {
    JPanel content = column();
    content.add(Theme.h2("Stocks"));
    content.add(Box.createVerticalStrut(16));
    holdingsEmptyLabel.setAlignmentX(LEFT_ALIGNMENT);
    content.add(holdingsEmptyLabel);
    content.add(holdingsRows);
    content.add(Box.createVerticalStrut(24));
    content.add(divider());
    content.add(Box.createVerticalStrut(20));

    JPanel watchlistHeader = new JPanel(new BorderLayout());
    watchlistHeader.setOpaque(false);
    watchlistHeader.setAlignmentX(LEFT_ALIGNMENT);
    watchlistHeader.add(Theme.h2("Watchlist"), BorderLayout.WEST);
    JButton add = Theme.linkButton("+ Add", 13, true, Theme.MUTED);
    add.addActionListener(e -> navigation.navigateTo(ViewNames.SEARCH));
    watchlistHeader.add(add, BorderLayout.EAST);
    watchlistHeader.setMaximumSize(
        new Dimension(Integer.MAX_VALUE, watchlistHeader.getPreferredSize().height));
    content.add(watchlistHeader);
    content.add(Box.createVerticalStrut(8));
    watchlistMessageLabel.setAlignmentX(LEFT_ALIGNMENT);
    content.add(watchlistMessageLabel);
    content.add(Box.createVerticalStrut(8));
    watchlistEmptyLabel.setAlignmentX(LEFT_ALIGNMENT);
    content.add(watchlistEmptyLabel);
    content.add(watchlistRows);
    content.add(Box.createVerticalStrut(24));

    JButton addSymbol = Theme.linkButton("+ Add a symbol", 13, false, Theme.MUTED);
    addSymbol.setHorizontalAlignment(JButton.CENTER);
    addSymbol.setBorderPainted(true);
    addSymbol.setBorder(new DashedBorder());
    addSymbol.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
    addSymbol.setPreferredSize(new Dimension(240, 40));
    addSymbol.addActionListener(e -> navigation.navigateTo(ViewNames.SEARCH));
    content.add(addSymbol);
    content.add(Box.createVerticalStrut(24));
    content.add(Theme.footnote("Click a row to open Stock detail."));
    content.add(Theme.footnote("Right-click a watchlist row to remove it."));

    RoundedPanel card = new RoundedPanel(new BorderLayout(), Theme.SURFACE, 16);
    card.setBorder(BorderFactory.createEmptyBorder(20, 20, 20, 20));
    card.setPreferredSize(new Dimension(280, 0));
    card.add(content, BorderLayout.NORTH);

    JPanel margin = new JPanel(new BorderLayout());
    margin.setOpaque(false);
    margin.setBorder(BorderFactory.createEmptyBorder(24, 16, 24, 24));
    margin.add(card);
    return margin;
  }

  private static JComponent divider() {
    JPanel line = new JPanel();
    line.setBackground(Theme.RAISED);
    line.setAlignmentX(Component.LEFT_ALIGNMENT);
    line.setPreferredSize(new Dimension(0, 1));
    line.setMaximumSize(new Dimension(Integer.MAX_VALUE, 1));
    return line;
  }

  private static JPanel column() {
    JPanel panel = new JPanel();
    panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
    panel.setOpaque(false);
    panel.setAlignmentX(LEFT_ALIGNMENT);
    return panel;
  }

  /** Dashed rounded outline used by "+ Add a symbol". */
  private static final class DashedBorder extends AbstractBorder {

    @Override
    public void paintBorder(Component c, Graphics g, int x, int y, int width, int height) {
      Graphics2D g2 = (Graphics2D) g.create();
      g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g2.setColor(Theme.BORDER);
      float[] dash = {4, 4};
      g2.setStroke(new BasicStroke(1, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 1, dash, 0));
      g2.drawRoundRect(x, y, width - 1, height - 1, 16, 16);
      g2.dispose();
    }

    @Override
    public Insets getBorderInsets(Component c) {
      return new Insets(10, 12, 10, 12);
    }
  }
}
