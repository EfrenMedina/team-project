package view;

import interfaceadapter.tradehistory.TradeHistoryController;
import interfaceadapter.tradehistory.TradeHistoryState;
import interfaceadapter.tradehistory.TradeHistoryViewModel;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.GridBagLayout;
import java.beans.PropertyChangeEvent;
import java.util.concurrent.ExecutionException;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import view.ui.AppTable;
import view.ui.Formatters;

/**
 * The Trade history screen (wireframe 08): filters for ticker and dates above a table of the
 * logged-in user's trades, newest first. The trades load each time the screen is opened and
 * each time the user clicks Apply or presses Enter in a filter. They load in the background,
 * so the window stays responsive, and only one load runs at a time.
 */
public class TradeHistoryView extends JPanel {

  private static final String[] COLUMNS = {"Date", "Ticker", "Qty", "Price", "Total"};
  private static final String TABLE_CARD = "table";
  private static final String EMPTY_CARD = "empty";
  private static final int FIELD_WIDTH = 150;

  final JTextField tickerField = Theme.textField();
  final JTextField fromField = Theme.textField();
  final JTextField toField = Theme.textField();
  final JButton applyButton = Theme.primaryButton("Apply");
  final JLabel errorLabel = Theme.label(" ", 12, false, Theme.DOWN);
  final JLabel emptyLabel = Theme.small(TradeHistoryState.NO_TRADES);
  final AppTable table = new AppTable(COLUMNS, 2, 3, 4);

  /** The latest background load, so tests can wait for it. */
  SwingWorker<Void, Void> lastLoad;

  private final CardLayout resultLayout = new CardLayout();
  private final JPanel results = new RoundedPanel(resultLayout, Theme.SURFACE, 16);
  private TradeHistoryController controller;

  /**
   * Builds the screen and starts listening to its view model.
   *
   * @param viewModel holds what the screen shows
   */
  public TradeHistoryView(TradeHistoryViewModel viewModel) {
    super(new BorderLayout(0, 24));
    setBackground(Theme.BACKGROUND);
    setBorder(BorderFactory.createEmptyBorder(48, 40, 40, 40));

    JPanel header = new JPanel();
    header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));
    header.setOpaque(false);
    header.add(Theme.h1("Trade history"));
    header.add(Box.createVerticalStrut(24));
    header.add(filterRow());
    header.add(Box.createVerticalStrut(8));
    header.add(errorLabel);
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

    viewModel.addPropertyChangeListener(this::onViewModelChange);
    // Enter in any filter box does the same as clicking Apply.
    applyButton.addActionListener(e -> load());
    tickerField.addActionListener(e -> load());
    fromField.addActionListener(e -> load());
    toField.addActionListener(e -> load());
  }

  /**
   * Connects the screen to its use case.
   *
   * @param controller where filter requests are sent
   */
  public void setController(TradeHistoryController controller) {
    this.controller = controller;
  }

  /** Loads the trades again. Called each time the screen is opened. */
  public void open() {
    load();
  }

  /**
   * Loads the trades with whatever is typed in the filters, in the background. Does nothing
   * while a load is already running (Apply is disabled then), so an older load can never
   * finish last and overwrite a newer result.
   */
  void load() {
    if (controller == null || !applyButton.isEnabled()) {
      return;
    }
    String ticker = tickerField.getText();
    String from = fromField.getText();
    String to = toField.getText();
    TradeHistoryController current = controller;
    applyButton.setEnabled(false);
    lastLoad = new SwingWorker<>() {
      @Override
      protected Void doInBackground() {
        current.execute(ticker, from, to);
        return null;
      }

      @Override
      protected void done() {
        applyButton.setEnabled(true);
        try {
          get();
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
        } catch (ExecutionException e) {
          errorLabel.setText("Could not load your trades.");
        }
      }
    };
    lastLoad.execute();
  }

  private void onViewModelChange(PropertyChangeEvent event) {
    if (TradeHistoryViewModel.STATE_PROPERTY.equals(event.getPropertyName())) {
      TradeHistoryState state = (TradeHistoryState) event.getNewValue();
      onSwingThread(() -> render(state));
    } else if (TradeHistoryViewModel.CLEARED_PROPERTY.equals(event.getPropertyName())) {
      onSwingThread(this::clearFilters);
    }
  }

  private static void onSwingThread(Runnable action) {
    if (SwingUtilities.isEventDispatchThread()) {
      action.run();
    } else {
      SwingUtilities.invokeLater(action);
    }
  }

  /**
   * Redraws the table and messages from a state. Must run on the Swing thread.
   *
   * @param state what to show
   */
  void render(TradeHistoryState state) {
    table.clearRows();
    for (TradeHistoryState.Row row : state.rows()) {
      table.addRow(
          row.soldAt(),
          row.ticker(),
          row.quantity(),
          Formatters.money(row.priceCents()),
          Formatters.money(row.totalCents()));
    }
    errorLabel.setText(state.error() == null ? " " : state.error());
    emptyLabel.setText(state.emptyMessage());
    resultLayout.show(results, state.rows().isEmpty() ? EMPTY_CARD : TABLE_CARD);
  }

  /** Empties the filter boxes, so the next user doesn't start with the last user's filters. */
  private void clearFilters() {
    tickerField.setText("");
    fromField.setText("");
    toField.setText("");
  }

  private JPanel filterRow() {
    JPanel row = new JPanel();
    row.setLayout(new BoxLayout(row, BoxLayout.X_AXIS));
    row.setOpaque(false);
    row.setAlignmentX(Component.LEFT_ALIGNMENT);
    row.add(labelled("Ticker", tickerField, "AAPL"));
    row.add(Box.createHorizontalStrut(12));
    row.add(labelled("From", fromField, "yyyy-MM-dd"));
    row.add(Box.createHorizontalStrut(12));
    row.add(labelled("To", toField, "yyyy-MM-dd"));
    row.add(Box.createHorizontalStrut(16));
    applyButton.setAlignmentY(Component.BOTTOM_ALIGNMENT);
    applyButton.setMaximumSize(applyButton.getPreferredSize());
    row.add(applyButton);
    row.add(Box.createHorizontalGlue());
    row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
    return row;
  }

  /** A caption above a text field, kept at its own size so it doesn't stretch across the row. */
  private static JPanel labelled(String label, JTextField field, String placeholder) {
    field.putClientProperty("JTextField.placeholderText", placeholder);
    field.setPreferredSize(new Dimension(FIELD_WIDTH, field.getPreferredSize().height));
    field.setMaximumSize(field.getPreferredSize());
    field.setAlignmentX(Component.LEFT_ALIGNMENT);
    JPanel panel = new JPanel();
    panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
    panel.setOpaque(false);
    panel.setAlignmentY(Component.BOTTOM_ALIGNMENT);
    JLabel caption = Theme.small(label);
    caption.setAlignmentX(Component.LEFT_ALIGNMENT);
    panel.add(caption);
    panel.add(Box.createVerticalStrut(4));
    panel.add(field);
    panel.setMaximumSize(panel.getPreferredSize());
    return panel;
  }

  private void styleTable() {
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
