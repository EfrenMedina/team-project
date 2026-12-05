package view;

import interfaceadapter.ViewNames;
import interfaceadapter.navigation.NavigationController;
import interfaceadapter.portfolio.PortfolioController;
import interfaceadapter.portfolio.PortfolioState;
import interfaceadapter.portfolio.PortfolioViewModel;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.beans.PropertyChangeEvent;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import view.ui.AppTable;
import view.ui.Formatters;

/**
 * The Portfolio screen (wireframe 07): total value, today's and all-time change, summary
 * cards for stocks, cash and profit or loss, and a table of holdings with their average cost,
 * price, market value and signed profit or loss. Every gain and loss is written with a + or −
 * sign, not colour alone. Clicking a holding opens its Stock detail.
 *
 * <p>The portfolio loads each time the screen is opened, in the background, because it fetches
 * a price for every holding. Only one load runs at a time.
 */
public class PortfolioView extends JPanel {

  private static final String[] COLUMNS = {
      "Symbol", "Shares", "Avg cost", "Price", "Market value", "Today", "Total P/L", "Return"};
  private static final String TABLE_CARD = "table";
  private static final String EMPTY_CARD = "empty";
  private static final String NO_DATA = "—";

  final JLabel totalValueLabel = Theme.hero(NO_DATA);
  final JLabel todayLabel = Theme.label(NO_DATA, 14, false, Theme.MUTED);
  final JLabel allTimeLabel = Theme.label(NO_DATA, 14, false, Theme.MUTED);
  final JLabel stocksLabel = cardValue();
  final JLabel holdingsLabel = Theme.small(" ");
  final JLabel cashLabel = cardValue();
  final JLabel unrealizedLabel = cardValue();
  final JLabel unrealizedPercentLabel = Theme.small(" ");
  final JLabel realizedLabel = cardValue();
  final JLabel messageLabel = Theme.label(" ", 12, false, Theme.DOWN);
  final JLabel emptyLabel = Theme.small(PortfolioState.NO_HOLDINGS);
  final AppTable table = new AppTable(COLUMNS, 1, 2, 3, 4);

  /** The latest background load, so tests can wait for it. */
  SwingWorker<Void, Void> lastLoad;

  private final CardLayout resultLayout = new CardLayout();
  private final JPanel results = new RoundedPanel(resultLayout, Theme.SURFACE, 16);
  private PortfolioController controller;
  private Consumer<String> openStock = ticker -> { };
  private List<PortfolioState.Row> shownRows = List.of();
  private boolean loading;

  /**
   * Builds the screen and starts listening to its view model.
   *
   * @param viewModel holds what the screen shows
   * @param navigation used by "See Realized gains"
   */
  public PortfolioView(PortfolioViewModel viewModel, NavigationController navigation) {
    super(new BorderLayout(0, 24));
    setBackground(Theme.BACKGROUND);
    setBorder(BorderFactory.createEmptyBorder(48, 40, 24, 40));

    JPanel header = new JPanel();
    header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));
    header.setOpaque(false);
    header.add(Theme.small("Total value"));
    header.add(Box.createVerticalStrut(4));
    header.add(totalValueLabel);
    header.add(Box.createVerticalStrut(4));
    header.add(changeRow());
    header.add(Box.createVerticalStrut(24));
    header.add(cards(navigation));
    header.add(Box.createVerticalStrut(8));
    header.add(messageLabel);
    add(header, BorderLayout.NORTH);

    styleTable();
    JScrollPane scroll = new JScrollPane(table);
    scroll.setBorder(null);
    scroll.getViewport().setBackground(Theme.SURFACE);
    results.add(scroll, TABLE_CARD);
    JPanel empty = new JPanel(new GridBagLayout());
    empty.setOpaque(false);
    empty.add(emptyLabel);
    results.add(empty, EMPTY_CARD);
    resultLayout.show(results, EMPTY_CARD);
    add(results, BorderLayout.CENTER);
    add(Theme.footnote("Click a holding to open its Stock detail."), BorderLayout.SOUTH);

    table.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    table.addMouseListener(new MouseAdapter() {
      @Override
      public void mouseClicked(MouseEvent event) {
        clickRow(table.rowAtPoint(event.getPoint()));
      }
    });
    viewModel.addPropertyChangeListener(this::onViewModelChange);
  }

  /**
   * Connects the screen to its use case.
   *
   * @param controller loads the portfolio
   */
  public void setController(PortfolioController controller) {
    this.controller = controller;
  }

  /**
   * Sets what happens when a holding is clicked.
   *
   * @param openStock given the holding's ticker; opens its Stock detail
   */
  public void setOpenStock(Consumer<String> openStock) {
    this.openStock = openStock;
  }

  /** Loads the portfolio again. Called each time the screen is opened. */
  public void open() {
    load();
  }

  /**
   * Loads the portfolio in the background. Does nothing while a load is already running, so
   * an older load can never finish last and overwrite a newer result.
   */
  void load() {
    if (controller == null || loading) {
      return;
    }
    PortfolioController current = controller;
    loading = true;
    lastLoad = new SwingWorker<>() {
      @Override
      protected Void doInBackground() {
        current.execute();
        return null;
      }

      @Override
      protected void done() {
        loading = false;
        try {
          get();
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
        } catch (ExecutionException e) {
          messageLabel.setText("Could not load your portfolio.");
        }
      }
    };
    lastLoad.execute();
  }

  /** Opens the Stock detail of the holding in a table row; the Total row does nothing. */
  void clickRow(int row) {
    if (row >= 0 && row < shownRows.size()) {
      openStock.accept(shownRows.get(row).ticker());
    }
  }

  private void onViewModelChange(PropertyChangeEvent event) {
    if (PortfolioViewModel.STATE_PROPERTY.equals(event.getPropertyName())) {
      PortfolioState state = (PortfolioState) event.getNewValue();
      if (SwingUtilities.isEventDispatchThread()) {
        render(state);
      } else {
        SwingUtilities.invokeLater(() -> render(state));
      }
    }
  }

  /**
   * Redraws the screen from a state. Must run on the Swing thread.
   *
   * @param state what to show
   */
  void render(PortfolioState state) {
    shownRows = state.rows();
    table.clearRows();
    for (PortfolioState.Row row : state.rows()) {
      table.addRow(
          row.ticker(),
          row.quantity(),
          Formatters.money(row.averageCostCents()),
          row.priceCents() == null ? NO_DATA : Formatters.money(row.priceCents()),
          Formatters.money(row.marketValueCents()),
          row.todayCents() == null ? NO_DATA : Formatters.signedMoney(row.todayCents()),
          row.unrealizedCents() == null ? NO_DATA : Formatters.signedMoney(row.unrealizedCents()),
          row.returnPercent() == null ? NO_DATA : signedPercent(row.returnPercent()));
    }
    if (!state.rows().isEmpty()) {
      table.addRow("Total", "", "", "",
          Formatters.money(state.stocksCents()),
          Formatters.signedMoney(state.todayCents()),
          Formatters.signedMoney(state.unrealizedCents()),
          signedPercent(state.unrealizedPercent()));
    }
    resultLayout.show(results, state.rows().isEmpty() ? EMPTY_CARD : TABLE_CARD);

    if (state.loaded()) {
      totalValueLabel.setText(Formatters.money(state.totalValueCents()));
      showChange(todayLabel, state.todayCents(), state.todayPercent(), "Today");
      showChange(allTimeLabel, state.allTimeCents(), state.allTimePercent(), "All time");
      stocksLabel.setText(Formatters.money(state.stocksCents()));
      int count = state.rows().size();
      holdingsLabel.setText(count + (count == 1 ? " holding" : " holdings"));
      cashLabel.setText(Formatters.money(state.cashCents()));
      unrealizedLabel.setText(Formatters.signedMoney(state.unrealizedCents()));
      unrealizedLabel.setForeground(colourOf(state.unrealizedCents(), Theme.TEXT));
      unrealizedPercentLabel.setText(signedPercent(state.unrealizedPercent()));
      unrealizedPercentLabel.setForeground(colourOf(state.unrealizedCents(), Theme.MUTED));
      realizedLabel.setText(Formatters.signedMoney(state.realizedCents()));
      realizedLabel.setForeground(colourOf(state.realizedCents(), Theme.TEXT));
    } else {
      for (JLabel label : List.of(totalValueLabel, todayLabel, allTimeLabel, stocksLabel,
          cashLabel, unrealizedLabel, realizedLabel)) {
        label.setText(NO_DATA);
      }
      todayLabel.setForeground(Theme.MUTED);
      allTimeLabel.setForeground(Theme.MUTED);
      unrealizedLabel.setForeground(Theme.TEXT);
      realizedLabel.setForeground(Theme.TEXT);
      holdingsLabel.setText(" ");
      unrealizedPercentLabel.setText(" ");
    }

    if (state.error() != null) {
      messageLabel.setForeground(Theme.DOWN);
      messageLabel.setText(state.error());
    } else if (state.notice() != null) {
      messageLabel.setForeground(Theme.MUTED);
      messageLabel.setText(state.notice());
    } else {
      messageLabel.setText(" ");
    }
  }

  /** Writes "+$80.83 (+0.80%) Today", coloured by sign. */
  private static void showChange(JLabel label, long cents, BigDecimal percent, String when) {
    label.setText(Formatters.signedMoney(cents) + " (" + signedPercent(percent) + ") " + when);
    label.setForeground(colourOf(cents, Theme.MUTED));
  }

  /**
   * Writes a percentage that is already times 100 with its sign: +1.09%, −6.55%, 0.00%.
   *
   * @param percent for example 1.09 for 1.09%
   * @return the formatted percentage
   */
  static String signedPercent(BigDecimal percent) {
    BigDecimal rounded = percent.setScale(2, RoundingMode.HALF_EVEN);
    String body = rounded.abs().toPlainString() + "%";
    if (rounded.signum() > 0) {
      return "+" + body;
    }
    return rounded.signum() < 0 ? Formatters.MINUS + body : body;
  }

  private static Color colourOf(long cents, Color zero) {
    if (cents > 0) {
      return Theme.UP;
    }
    return cents < 0 ? Theme.DOWN : zero;
  }

  private JComponent changeRow() {
    JPanel row = new JPanel();
    row.setLayout(new BoxLayout(row, BoxLayout.X_AXIS));
    row.setOpaque(false);
    row.setAlignmentX(Component.LEFT_ALIGNMENT);
    row.add(todayLabel);
    row.add(Box.createHorizontalStrut(16));
    row.add(allTimeLabel);
    row.add(Box.createHorizontalGlue());
    return row;
  }

  private JComponent cards(NavigationController navigation) {
    JPanel row = new JPanel(new GridLayout(1, 4, 16, 0));
    row.setOpaque(false);
    row.setAlignmentX(Component.LEFT_ALIGNMENT);
    row.add(card("Stocks", stocksLabel, holdingsLabel));
    row.add(card("Cash", cashLabel, Theme.small("Available to buy")));
    row.add(card("Unrealized P/L", unrealizedLabel, unrealizedPercentLabel));
    JButton seeRealized = Theme.linkButton("See Realized gains ›", 12, false, Theme.MUTED);
    seeRealized.addActionListener(e -> navigation.navigateTo(ViewNames.REALIZED_GAINS));
    row.add(card("Realized P/L", realizedLabel, seeRealized));
    row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
    return row;
  }

  private static JComponent card(String title, JLabel value, JComponent caption) {
    JPanel card = new RoundedPanel(null, Theme.SURFACE, 16);
    card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
    card.setBorder(BorderFactory.createEmptyBorder(20, 20, 20, 20));
    card.add(Theme.small(title));
    card.add(Box.createVerticalStrut(8));
    card.add(value);
    card.add(Box.createVerticalStrut(4));
    caption.setAlignmentX(Component.LEFT_ALIGNMENT);
    card.add(caption);
    return card;
  }

  private static JLabel cardValue() {
    return Theme.label(NO_DATA, 20, false, Theme.TEXT);
  }

  private void styleTable() {
    table.useSignedColumns(5, 6, 7);
    table.setBackground(Theme.SURFACE);
    table.setForeground(Theme.TEXT);
    table.setRowHeight(44);
    table.setShowGrid(false);
    table.setIntercellSpacing(new Dimension(0, 0));
    table.getTableHeader().setBackground(Theme.SURFACE);
    table.getTableHeader().setForeground(Theme.MUTED);
    table.getTableHeader().setReorderingAllowed(false);
  }
}
