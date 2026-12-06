package view;

import interfaceadapter.realizedgains.RealizedGainsController;
import interfaceadapter.realizedgains.RealizedGainsState;
import interfaceadapter.realizedgains.RealizedGainsViewModel;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.beans.PropertyChangeEvent;
import java.util.List;
import java.util.concurrent.ExecutionException;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultComboBoxModel;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import view.ui.AppTable;
import view.ui.Formatters;

/**
 * The Realized gains screen (wireframe 10): a year picker, cards for the net realized gain,
 * the gains and the losses, a table of every sale with its proceeds, cost basis, gain and
 * return, and a bar chart of the net gain of each ticker. Every gain and loss is written with
 * a + or − sign, not colour alone.
 *
 * <p>The report loads in the background each time the screen is opened, and again when
 * another year is picked. Only one load runs at a time; a year picked meanwhile is loaded
 * as soon as the running load finishes.
 */
public class RealizedGainsView extends JPanel {

  /** The year picker's first choice. */
  static final String ALL_TIME = "All time";

  private static final String[] COLUMNS = {
      "Sell date", "Symbol", "Shares", "Proceeds", "Cost basis", "Fees", "Realized gain",
      "Return"};
  private static final String TABLE_CARD = "table";
  private static final String EMPTY_CARD = "empty";
  private static final String NO_DATA = "—";
  private static final int MAX_CHART_ROWS = 5;

  final JComboBox<String> yearBox = new JComboBox<>(new String[] {ALL_TIME});
  final JLabel netLabel = cardValue();
  final JLabel netCountLabel = Theme.small(" ");
  final JLabel gainsLabel = cardValue();
  final JLabel gainCountLabel = Theme.small(" ");
  final JLabel lossesLabel = cardValue();
  final JLabel lossCountLabel = Theme.small(" ");
  final JLabel messageLabel = Theme.label(" ", 13, false, Theme.DOWN);
  final JLabel emptyLabel = Theme.small(RealizedGainsState.NO_SALES);
  final AppTable table = new AppTable(COLUMNS, 2, 3, 4, 5);
  final GainBarChart chart = new GainBarChart();

  /** The latest background load, so tests can wait for it. */
  SwingWorker<Void, Void> lastLoad;

  private final CardLayout resultLayout = new CardLayout();
  private final JPanel results = new RoundedPanel(resultLayout, Theme.SURFACE, 16);
  private final JPanel chartSection = new JPanel(new BorderLayout(0, 12));
  private final JScrollPane chartScroll = new JScrollPane(chart);
  private RealizedGainsController controller;
  private Integer wantedYear;
  private boolean loading;
  private boolean reloadWhenDone;
  private boolean updatingYears;

  /**
   * Builds the screen and starts listening to its view model.
   *
   * @param viewModel holds what the screen shows
   */
  public RealizedGainsView(RealizedGainsViewModel viewModel) {
    super(new BorderLayout(0, 24));
    setBackground(Theme.BACKGROUND);
    setBorder(BorderFactory.createEmptyBorder(48, 40, 24, 40));
    table.getAccessibleContext().setAccessibleName("Sales");

    JPanel header = new JPanel();
    header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));
    header.setOpaque(false);
    header.add(titleRow());
    header.add(Box.createVerticalStrut(24));
    header.add(cards());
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

    chartSection.setOpaque(false);
    chartSection.add(Theme.bodyBold("Realized gain by symbol"), BorderLayout.NORTH);
    chartScroll.setBorder(null);
    chartScroll.setOpaque(false);
    chartScroll.getViewport().setOpaque(false);
    chartSection.add(chartScroll, BorderLayout.CENTER);
    chartSection.setVisible(false);

    JPanel body = new JPanel(new BorderLayout(0, 24));
    body.setOpaque(false);
    body.add(results, BorderLayout.CENTER);
    body.add(chartSection, BorderLayout.SOUTH);
    add(body, BorderLayout.CENTER);
    add(Theme.footnote("Cost basis uses the average cost per share. Realized gain is after "
        + "fees: the sale's commission and the buy commissions of the shares sold."),
        BorderLayout.SOUTH);

    yearBox.getAccessibleContext().setAccessibleName("Year");
    yearBox.addActionListener(e -> {
      if (!updatingYears) {
        pickYear(yearOf((String) yearBox.getSelectedItem()));
      }
    });
    viewModel.addPropertyChangeListener(this::onViewModelChange);
  }

  /**
   * Connects the screen to its use case.
   *
   * @param controller loads the report
   */
  public void setController(RealizedGainsController controller) {
    this.controller = controller;
  }

  /** Loads the report again, for the year on show. Called each time the screen is opened. */
  public void open() {
    load();
  }

  /**
   * Loads the report for another year.
   *
   * @param year the year to show, or null for all time
   */
  void pickYear(Integer year) {
    wantedYear = year;
    load();
  }

  /**
   * Loads the report in the background. While a load is running, remembers to load again
   * when it finishes, so an older load can never overwrite a newer choice.
   */
  void load() {
    if (controller == null) {
      return;
    }
    if (loading) {
      reloadWhenDone = true;
      return;
    }
    RealizedGainsController current = controller;
    Integer year = wantedYear;
    loading = true;
    lastLoad = new SwingWorker<>() {
      @Override
      protected Void doInBackground() {
        current.execute(year);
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
          messageLabel.setForeground(Theme.DOWN);
          messageLabel.setText("Could not load your realized gains.");
        }
        if (reloadWhenDone) {
          reloadWhenDone = false;
          load();
        }
      }
    };
    lastLoad.execute();
  }

  private void onViewModelChange(PropertyChangeEvent event) {
    if (RealizedGainsViewModel.STATE_PROPERTY.equals(event.getPropertyName())) {
      RealizedGainsState state = (RealizedGainsState) event.getNewValue();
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
  void render(RealizedGainsState state) {
    if (!state.loaded()) {
      // Logged out: the next user starts on all time.
      wantedYear = null;
    }
    showYears(state);

    table.clearRows();
    for (RealizedGainsState.Row row : state.rows()) {
      table.addRow(
          row.date(),
          row.ticker(),
          row.quantity(),
          Formatters.money(row.proceedsCents()),
          Formatters.money(row.costCents()),
          Formatters.money(row.feesCents()),
          Formatters.signedMoney(row.gainCents()),
          PortfolioView.signedPercent(row.returnPercent()));
    }
    if (!state.rows().isEmpty()) {
      table.addRow("Total", "", "",
          Formatters.money(state.totalProceedsCents()),
          Formatters.money(state.totalCostCents()),
          Formatters.money(state.totalFeesCents()),
          Formatters.signedMoney(state.netCents()),
          PortfolioView.signedPercent(state.returnPercent()));
    }
    emptyLabel.setText(state.emptyMessage() == null ? " " : state.emptyMessage());
    resultLayout.show(results, state.rows().isEmpty() ? EMPTY_CARD : TABLE_CARD);

    chart.setBars(state.bySymbol());
    chartSection.setVisible(!state.bySymbol().isEmpty());
    int shownBars = Math.min(MAX_CHART_ROWS, Math.max(1, state.bySymbol().size()));
    chartScroll.setPreferredSize(new Dimension(400, shownBars * GainBarChart.ROW_HEIGHT));

    if (state.loaded()) {
      int sales = state.rows().size();
      showAmount(netLabel, state.netCents());
      netCountLabel.setText(count(sales));
      showAmount(gainsLabel, state.gainsCents());
      gainCountLabel.setText(count(state.gainCount()));
      showAmount(lossesLabel, state.lossesCents());
      lossCountLabel.setText(count(state.lossCount()));
    } else {
      for (JLabel label : List.of(netLabel, gainsLabel, lossesLabel)) {
        label.setText(NO_DATA);
        label.setForeground(Theme.TEXT);
      }
      for (JLabel label : List.of(netCountLabel, gainCountLabel, lossCountLabel)) {
        label.setText(" ");
      }
    }

    if (state.error() != null) {
      messageLabel.setForeground(Theme.DOWN);
      messageLabel.setText(state.error());
    } else {
      messageLabel.setText(" ");
    }
    revalidate();
    repaint();
  }

  /** Fills the year picker with "All time" and every year with a sale, and selects one. */
  private void showYears(RealizedGainsState state) {
    updatingYears = true;
    try {
      DefaultComboBoxModel<String> model = new DefaultComboBoxModel<>();
      model.addElement(ALL_TIME);
      for (Integer year : state.years()) {
        model.addElement(String.valueOf(year));
      }
      Integer shown = state.loaded() ? state.year() : null;
      if (shown != null && model.getIndexOf(String.valueOf(shown)) < 0) {
        model.addElement(String.valueOf(shown));
      }
      model.setSelectedItem(shown == null ? ALL_TIME : String.valueOf(shown));
      yearBox.setModel(model);
    } finally {
      updatingYears = false;
    }
  }

  /** The year a picker choice stands for, or null for "All time". */
  static Integer yearOf(String choice) {
    if (choice == null || ALL_TIME.equals(choice)) {
      return null;
    }
    return Integer.valueOf(choice);
  }

  /** Writes "1 sale" or "3 sales". */
  static String count(int sales) {
    return sales + (sales == 1 ? " sale" : " sales");
  }

  private static void showAmount(JLabel label, long cents) {
    label.setText(Formatters.signedMoney(cents));
    label.setForeground(PortfolioView.colourOf(cents, Theme.TEXT));
  }

  private JComponent titleRow() {
    JPanel row = new JPanel(new BorderLayout());
    row.setOpaque(false);
    row.setAlignmentX(Component.LEFT_ALIGNMENT);
    row.add(Theme.h1("Realized gains"), BorderLayout.WEST);
    yearBox.setFont(Theme.font(14, false));
    yearBox.setPrototypeDisplayValue("All time   ");
    JPanel right = new JPanel();
    right.setOpaque(false);
    right.add(yearBox);
    row.add(right, BorderLayout.EAST);
    row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
    return row;
  }

  private JComponent cards() {
    JPanel row = new JPanel(new GridLayout(1, 3, 16, 0));
    row.setOpaque(false);
    row.setAlignmentX(Component.LEFT_ALIGNMENT);
    row.add(card("Net realized", netLabel, netCountLabel));
    row.add(card("Gains", gainsLabel, gainCountLabel));
    row.add(card("Losses", lossesLabel, lossCountLabel));
    row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
    return row;
  }

  private static JComponent card(String title, JLabel value, JLabel caption) {
    JPanel card = new RoundedPanel(null, Theme.SURFACE, 16);
    card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
    card.setBorder(BorderFactory.createEmptyBorder(20, 20, 20, 20));
    card.add(Theme.small(title));
    card.add(Box.createVerticalStrut(8));
    card.add(value);
    card.add(Box.createVerticalStrut(4));
    card.add(caption);
    return card;
  }

  private static JLabel cardValue() {
    return Theme.label(NO_DATA, 20, false, Theme.TEXT);
  }

  private void styleTable() {
    table.useSignedColumns(6, 7);
    table.setBackground(Theme.SURFACE);
    table.setForeground(Theme.TEXT);
    table.setRowHeight(44);
    table.setShowGrid(false);
    table.setIntercellSpacing(new Dimension(0, 0));
    table.getTableHeader().setBackground(Theme.SURFACE);
    table.getTableHeader().setForeground(Theme.MUTED);
    table.getTableHeader().setReorderingAllowed(false);
  }

  /** The year on show, or null for all time; for tests. */
  Integer wantedYear() {
    return wantedYear;
  }
}
