package view;

import interfaceadapter.ViewNames;
import interfaceadapter.buy.BuyConfirmation;
import interfaceadapter.buy.BuyController;
import interfaceadapter.buy.BuyPreview;
import interfaceadapter.buy.BuyState;
import interfaceadapter.buy.BuyViewModel;
import interfaceadapter.buy.PreviewBuyController;
import interfaceadapter.navigation.NavigationController;
import interfaceadapter.sell.SellConfirmation;
import interfaceadapter.sell.SellController;
import interfaceadapter.sell.SellState;
import interfaceadapter.sell.SellViewModel;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import view.ui.Formatters;

/**
 * The trade ticket for buying (US-05) or selling (US-06) shares at the market price
 * (wireframe 05). A Buy/Sell toggle at the top picks the side. It shows a form until an order
 * is filled, then a success screen in its place; a sale's success screen shows the realized
 * gain or loss.
 *
 * <p>The ticket gives each order a random id when it opens and whenever the side, the ticker
 * or the number of shares changes. Every click sends that same id until then, so a double
 * click can't trade twice: the use case sees the id again and does nothing. The button is
 * also disabled while an order is running, but that's only a convenience; the id is the
 * guarantee.
 */
public class TradeTicketView extends JPanel {

  /** Shown by the ticket's own quick check when no stock was entered. */
  static final String MISSING_TICKER = "Choose a stock to buy";

  /** Shown by the ticket's own quick check when no stock was entered to sell. */
  static final String MISSING_TICKER_TO_SELL = "Choose a stock to sell";

  /** Shown by the ticket's own quick check when the shares aren't a whole number above 0. */
  static final String INVALID_SHARES = "Enter a whole number of shares greater than zero";


  /** Shown when the buy stops unexpectedly, for example because the database failed. */
  static final String UNEXPECTED_ERROR = "Your order could not be saved. Please try again";

  private static final String FORM_CARD = "form";
  private static final String SUCCESS_CARD = "success";
  private static final String SELL_SUCCESS_CARD = "sellSuccess";
  private static final String BUY_BUTTON_CARD = "buyButton";
  private static final String SELL_BUTTON_CARD = "sellButton";

  final JTextField tickerField = Theme.textField();
  final JTextField sharesField = Theme.textField();
  final JToggleButton buyToggle = sideToggle("Buy");
  final JToggleButton sellToggle = sideToggle("Sell");
  final JLabel titleLabel = Theme.h1("Buy shares");
  final JLabel footnoteLabel = Theme.footnote("Buy is disabled while an order is sent");
  final JButton buyButton = Theme.primaryButton("Buy");
  final JButton sellButton = Theme.primaryButton("Sell");
  final JLabel errorLabel = Theme.label(" ", 13, false, Theme.DOWN);

  /** Shown in the estimate rows until the order on the form has been priced. */
  static final String NO_ESTIMATE = "—";

  final JLabel estimatedPriceValue = Theme.body(NO_ESTIMATE);
  final JLabel estimatedCommissionValue = Theme.body(NO_ESTIMATE);
  final JLabel estimatedTotalLabel = Theme.bodyBold("Estimated total");
  final JLabel estimatedTotalValue = Theme.bodyBold(NO_ESTIMATE);

  final JLabel boughtLabel = Theme.body(" ");
  final JLabel priceValue = Theme.body(" ");
  final JLabel commissionValue = Theme.body(" ");
  final JLabel totalCostValue = Theme.bodyBold(" ");
  final JLabel cashAfterValue = Theme.body(" ");
  final JButton doneButton = Theme.primaryButton("Done");

  final JLabel soldLabel = Theme.body(" ");
  final JLabel sellPriceValue = Theme.body(" ");
  final JLabel proceedsValue = Theme.body(" ");
  final JLabel sellCommissionValue = Theme.body(" ");
  final JLabel gainTitle = Theme.bodyBold("Realized gain");
  final JLabel gainValue = Theme.bodyBold(" ");
  final JLabel sellCashAfterValue = Theme.body(" ");
  final JLabel sharesLeftValue = Theme.body(" ");
  final JButton sellDoneButton = Theme.primaryButton("Done");

  /** The latest background buy or sell, so tests can wait for it. */
  SwingWorker<Void, Void> lastAttempt;

  /** The latest background preview, so tests can wait for it. */
  SwingWorker<Void, Void> lastPreview;

  /** How long typing must pause before the order is priced, in milliseconds. */
  private static final int PREVIEW_DELAY_MS = 300;

  /** Prices the order once typing pauses, so each key press doesn't fetch a price. */
  private final Timer previewTimer = new Timer(PREVIEW_DELAY_MS, e -> requestPreview());

  /** Where the order is sent to be priced; set by the app after the use case is built. */
  private PreviewBuyController previewController;

  private final CardLayout cards = new CardLayout();
  private final JPanel body = new JPanel(cards);
  private final CardLayout actionCards = new CardLayout();
  private final JPanel actionButton = new JPanel(actionCards);

  /** The trade ticket's buy state, set by the buy presenter. */
  private final BuyViewModel buyViewModel;

  /** The trade ticket's sell state, set by the sell presenter. */
  private final SellViewModel sellViewModel;

  /** Where "Buy" clicks are sent; set by the app after the use case is built. */
  private BuyController buyController;

  /** Where "Sell" clicks are sent; set by the app after the use case is built. */
  private SellController sellController;

  /** Whether the ticket is on the Sell side of the toggle. */
  private boolean selling;

  /** The current order's id, sent with every click until the order changes. */
  private String orderId = newOrderId();

  /**
   * Builds a ticket that can only show buys, with a sell view model nobody else uses. Kept so
   * code written before selling existed still works.
   *
   * @param buyViewModel the trade ticket's buy view model
   * @param navigation used by "Done" to go back to the stock
   * @throws NullPointerException if either argument is null
   */
  public TradeTicketView(BuyViewModel buyViewModel, NavigationController navigation) {
    this(buyViewModel, new SellViewModel(), navigation);
  }

  /**
   * Builds the ticket and starts listening to its view models.
   *
   * @param buyViewModel the trade ticket's buy view model
   * @param sellViewModel the trade ticket's sell view model
   * @param navigation used by "Done" to go back to the stock
   * @throws NullPointerException if any argument is null
   */
  public TradeTicketView(BuyViewModel buyViewModel, SellViewModel sellViewModel,
      NavigationController navigation) {
    super(new BorderLayout());
    this.buyViewModel = Objects.requireNonNull(buyViewModel, "buyViewModel");
    this.sellViewModel = Objects.requireNonNull(sellViewModel, "sellViewModel");
    Objects.requireNonNull(navigation, "navigation");
    setBackground(Theme.BACKGROUND);
    setBorder(BorderFactory.createEmptyBorder(48, 40, 24, 40));

    body.setOpaque(false);
    body.add(form(), FORM_CARD);
    body.add(successScreen(), SUCCESS_CARD);
    body.add(sellSuccessScreen(), SELL_SUCCESS_CARD);
    add(body, BorderLayout.CENTER);

    // A changed order is a new order, so it gets a new id (decision 8), and a new estimate.
    previewTimer.setRepeats(false);
    DocumentListener orderChanged = new DocumentListener() {
      @Override
      public void insertUpdate(DocumentEvent e) {
        orderChanged();
      }

      @Override
      public void removeUpdate(DocumentEvent e) {
        orderChanged();
      }

      @Override
      public void changedUpdate(DocumentEvent e) {
        orderChanged();
      }
    };
    tickerField.getDocument().addDocumentListener(orderChanged);
    sharesField.getDocument().addDocumentListener(orderChanged);

    ButtonGroup sides = new ButtonGroup();
    sides.add(buyToggle);
    sides.add(sellToggle);
    ArrowKeyGroup.link(List.of(buyToggle, sellToggle));
    buyToggle.setSelected(true);
    buyToggle.addActionListener(e -> setSelling(false));
    sellToggle.addActionListener(e -> setSelling(true));

    buyButton.addActionListener(e -> buy());
    sellButton.addActionListener(e -> sell());
    // Enter in either field presses Buy or Sell. Through the button, so it does nothing while
    // the button is off waiting for an order, the same as clicking.
    tickerField.addActionListener(e -> (selling ? sellButton : buyButton).doClick());
    sharesField.addActionListener(e -> (selling ? sellButton : buyButton).doClick());
    doneButton.addActionListener(e -> navigation.navigateTo(ViewNames.STOCK_DETAIL));
    sellDoneButton.addActionListener(e -> navigation.navigateTo(ViewNames.STOCK_DETAIL));

    buyViewModel.addPropertyChangeListener(event -> {
      if (BuyViewModel.STATE_PROPERTY.equals(event.getPropertyName())) {
        onSwingThread(() -> showState((BuyState) event.getNewValue()));
      }
    });
    sellViewModel.addPropertyChangeListener(event -> {
      if (SellViewModel.STATE_PROPERTY.equals(event.getPropertyName())) {
        onSwingThread(() -> showSellState((SellState) event.getNewValue()));
      } else if (SellViewModel.CLEARED_PROPERTY.equals(event.getPropertyName())) {
        onSwingThread(this::clearForNextUser);
      }
    });
    showState(buyViewModel.getState());
  }

  /**
   * Sets where "Buy" clicks are sent. The app calls this once, after building the buy use
   * case.
   *
   * @param buyController the controller to call
   */
  public void setBuyController(BuyController buyController) {
    this.buyController = buyController;
  }

  /**
   * Sets where the order is sent to be priced, so the fee and estimated total show before
   * "Buy" is clicked. The app calls this once, after building the preview use case.
   *
   * @param previewController the controller to call
   */
  public void setPreviewController(PreviewBuyController previewController) {
    this.previewController = previewController;
  }

  /**
   * Sets where "Sell" clicks are sent. The app calls this once, after building the sell use
   * case.
   *
   * @param sellController the controller to call
   */
  public void setSellController(SellController sellController) {
    this.sellController = sellController;
  }

  /**
   * Gets the ticket ready for a new order: a new order id, no shares, no error, and the form
   * on show. The ticker and the Buy/Sell side are kept, so the link that opens the ticket can
   * set them first with {@link #setTicker} and {@link #setSelling}.
   */
  public void open() {
    sharesField.setText("");
    orderId = newOrderId();
    sellViewModel.setState(SellState.EMPTY);
    buyViewModel.setState(BuyState.EMPTY);
  }

  /**
   * Switches the ticket between buying and selling, for the toggle and for the stock screen's
   * "Sell" button. A different side is a different order, so it gets a new id, and any error
   * from the other side is cleared.
   *
   * @param selling {@code true} for Sell, {@code false} for Buy
   */
  public void setSelling(boolean selling) {
    this.selling = selling;
    (selling ? sellToggle : buyToggle).setSelected(true);
    titleLabel.setText(selling ? "Sell shares" : "Buy shares");
    footnoteLabel.setText(selling
        ? "Sell is disabled while an order is sent" : "Buy is disabled while an order is sent");
    actionCards.show(actionButton, selling ? SELL_BUTTON_CARD : BUY_BUTTON_CARD);
    estimatedTotalLabel.setText(selling ? "Estimated proceeds" : "Estimated total");
    showPreview(buyViewModel.getState().preview());
    orderId = newOrderId();
    errorLabel.setText(" ");
    cards.show(body, FORM_CARD);
  }

  /**
   * Gets the ticket ready for whoever logs in next: back on the Buy side, with the last user's
   * stock and shares removed.
   */
  private void clearForNextUser() {
    tickerField.setText("");
    sharesField.setText("");
    setSelling(false);
  }

  /**
   * Returns whether the ticket is on the Sell side.
   *
   * @return {@code true} when selling
   */
  boolean isSelling() {
    return selling;
  }

  /**
   * Fills in the stock to buy, for the stock screen's "Buy" button.
   *
   * @param ticker the stock's ticker, such as {@code AAPL}
   */
  public void setTicker(String ticker) {
    tickerField.setText(ticker);
  }

  /**
   * Returns the order id the next click will send.
   *
   * @return the current order id
   */
  String currentOrderId() {
    return orderId;
  }

  // ---- Layout ----

  /** The width of everything inside a card, in pixels. */
  private static final int CARD_CONTENT_WIDTH = 360;

  /** The width of the text fields, in pixels. */
  private static final int FIELD_WIDTH = 180;

  private JComponent form() {
    CardBuilder card = new CardBuilder();
    card.add(titleLabel, 0);
    card.add(Theme.small("Market order: fills at the current price"), 6);
    JPanel toggles = new JPanel(new GridLayout(1, 2, 8, 0));
    toggles.setOpaque(false);
    toggles.add(buyToggle);
    toggles.add(sellToggle);
    card.add(toggles, 24);
    // Each caption is its field's accessible name, for screen readers
    JLabel stockCaption = Theme.body("Stock");
    stockCaption.setLabelFor(tickerField);
    JLabel sharesCaption = Theme.body("Shares");
    sharesCaption.setLabelFor(sharesField);
    card.add(row(stockCaption, sized(tickerField, SwingConstants.LEFT)), 24);
    card.add(row(sharesCaption, sized(sharesField, SwingConstants.RIGHT)), 16);
    card.add(divider(), 28);
    card.add(row(Theme.body("Price per share (est.)"), estimatedPriceValue), 20);
    card.add(row(Theme.body("Commission"), estimatedCommissionValue), 12);
    card.add(row(estimatedTotalLabel, estimatedTotalValue), 12);
    card.add(divider(), 20);
    card.add(centred(errorLabel), 20);
    actionButton.setOpaque(false);
    actionButton.add(fullWidth(buyButton), BUY_BUTTON_CARD);
    actionButton.add(fullWidth(sellButton), SELL_BUTTON_CARD);
    card.add(actionButton, 12);
    card.add(centred(footnoteLabel), 16);
    return centredOnPage(card.panel);
  }

  private JComponent successScreen() {
    CardBuilder card = new CardBuilder();
    card.add(Theme.label("Order filled", 28, true, Theme.UP), 0);
    card.add(boughtLabel, 6);
    card.add(divider(), 28);
    card.add(row(Theme.body("Price per share"), priceValue), 20);
    card.add(row(Theme.body("Commission"), commissionValue), 12);
    card.add(row(Theme.bodyBold("Total cost"), totalCostValue), 12);
    card.add(divider(), 20);
    card.add(row(Theme.body("Cash left"), cashAfterValue), 20);
    card.add(fullWidth(doneButton), 32);
    return centredOnPage(card.panel);
  }

  private JComponent sellSuccessScreen() {
    CardBuilder card = new CardBuilder();
    card.add(Theme.label("Order filled", 28, true, Theme.UP), 0);
    card.add(soldLabel, 6);
    card.add(divider(), 28);
    card.add(row(Theme.body("Price per share"), sellPriceValue), 20);
    card.add(row(Theme.body("Proceeds"), proceedsValue), 12);
    card.add(row(Theme.body("Commission"), sellCommissionValue), 12);
    card.add(row(gainTitle, gainValue), 12);
    card.add(divider(), 20);
    card.add(row(Theme.body("Cash now"), sellCashAfterValue), 20);
    card.add(row(Theme.body("Shares left"), sharesLeftValue), 12);
    card.add(fullWidth(sellDoneButton), 32);
    return centredOnPage(card.panel);
  }

  /** One half of the Buy/Sell toggle. */
  private static JToggleButton sideToggle(String text) {
    JToggleButton toggle = new JToggleButton(text);
    toggle.setFont(Theme.font(14, true));
    toggle.putClientProperty("FlatLaf.style", "arc: 999; focusWidth: 0; innerFocusWidth: 0;"
        + "selectedBackground: #3A4049; selectedForeground: #ECEEF1;");
    return toggle;
  }

  /** Stacks components in a rounded card, one per row, each as wide as the card. */
  private static final class CardBuilder {
    private final RoundedPanel panel = new RoundedPanel(new GridBagLayout(), Theme.SURFACE, 20);
    private int row;

    CardBuilder() {
      panel.setBorder(BorderFactory.createEmptyBorder(36, 36, 36, 36));
      // An invisible strut fixes the card's width.
      add(Box.createHorizontalStrut(CARD_CONTENT_WIDTH), 0);
    }

    void add(Component component, int spaceAbove) {
      GridBagConstraints c = new GridBagConstraints();
      c.gridx = 0;
      c.gridy = row++;
      c.weightx = 1;
      c.fill = GridBagConstraints.HORIZONTAL;
      c.insets = new Insets(spaceAbove, 0, 0, 0);
      panel.add(component, c);
    }
  }

  /** A label on the left and a value or field on the right. */
  private static JComponent row(JComponent left, JComponent right) {
    JPanel row = new JPanel(new BorderLayout(16, 0));
    row.setOpaque(false);
    row.add(left, BorderLayout.WEST);
    if (right instanceof JLabel value) {
      // A value fills the rest of the row and sits on the right, so it's never clipped.
      value.setHorizontalAlignment(SwingConstants.RIGHT);
      // Room for the last digit, which some fonts draw a pixel past the measured width.
      value.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 2));
      row.add(value, BorderLayout.CENTER);
    } else {
      row.add(right, BorderLayout.EAST);
    }
    return row;
  }

  private static JComponent sized(JTextField field, int alignment) {
    field.setPreferredSize(new Dimension(FIELD_WIDTH, 40));
    field.setHorizontalAlignment(alignment);
    return field;
  }

  private static JComponent fullWidth(JButton button) {
    JPanel holder = new JPanel(new BorderLayout());
    holder.setOpaque(false);
    holder.add(button, BorderLayout.CENTER);
    return holder;
  }

  private static JComponent centred(JLabel label) {
    label.setHorizontalAlignment(SwingConstants.CENTER);
    return label;
  }

  private static JComponent divider() {
    JPanel line = new JPanel();
    line.setBackground(Theme.BORDER);
    line.setPreferredSize(new Dimension(1, 1));
    return line;
  }

  /** Puts a card in the middle of the page, near the top. */
  private static JComponent centredOnPage(JComponent card) {
    JPanel page = new JPanel(new GridBagLayout());
    page.setOpaque(false);
    GridBagConstraints c = new GridBagConstraints();
    c.anchor = GridBagConstraints.NORTH;
    c.weightx = 1;
    c.weighty = 1;
    c.insets = new Insets(24, 0, 0, 0);
    page.add(card, c);
    return page;
  }

  // ---- Behaviour ----

  /**
   * Does the quick, non-authoritative check, then sends the order in the background. The use
   * case checks everything again (decision 14).
   */
  private void buy() {
    String ticker = tickerField.getText().strip();
    if (ticker.isEmpty()) {
      errorLabel.setText("! " + MISSING_TICKER);
      return;
    }
    long shares = parseShares(sharesField.getText());
    if (shares <= 0) {
      errorLabel.setText("! " + INVALID_SHARES);
      return;
    }
    if (buyController == null) {
      return;
    }
    errorLabel.setText(" ");
    String id = orderId;
    BuyController controller = buyController;
    buyButton.setEnabled(false);
    lastAttempt = new SwingWorker<>() {
      @Override
      protected Void doInBackground() {
        controller.execute(id, ticker, shares);
        return null;
      }

      @Override
      protected void done() {
        buyButton.setEnabled(true);
        try {
          get();
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
        } catch (ExecutionException e) {
          // Trying again is safe: it sends the same order id, so it can't buy twice.
          errorLabel.setText("! " + UNEXPECTED_ERROR);
        }
      }
    };
    lastAttempt.execute();
  }

  /**
   * Does the quick, non-authoritative check, then sends the sell in the background. The use
   * case checks everything again, including whether enough shares are held.
   */
  private void sell() {
    String ticker = tickerField.getText().strip();
    if (ticker.isEmpty()) {
      errorLabel.setText("! " + MISSING_TICKER_TO_SELL);
      return;
    }
    long shares = parseShares(sharesField.getText());
    if (shares <= 0) {
      errorLabel.setText("! " + INVALID_SHARES);
      return;
    }
    if (sellController == null) {
      return;
    }
    errorLabel.setText(" ");
    String id = orderId;
    SellController controller = sellController;
    sellButton.setEnabled(false);
    lastAttempt = new SwingWorker<>() {
      @Override
      protected Void doInBackground() {
        controller.execute(id, ticker, shares);
        return null;
      }

      @Override
      protected void done() {
        sellButton.setEnabled(true);
        try {
          get();
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
        } catch (ExecutionException e) {
          // Trying again is safe: it sends the same order id, so it can't sell twice.
          errorLabel.setText("! " + UNEXPECTED_ERROR);
        }
      }
    };
    lastAttempt.execute();
  }

  /**
   * Shows an error from the use case under the form, or clears it when {@code error} is null.
   *
   * <p>A refused order, such as selling more shares than are held, is saved as rejected and
   * uses up its order id. So the next click gets a new id; with the old one the use case would
   * treat it as a repeat of the rejected order and show nothing, and the error would disappear
   * on every click after the first.
   *
   * @param error the message to show, or null for none
   */
  private void showError(String error) {
    if (error == null) {
      errorLabel.setText(" ");
      return;
    }
    orderId = newOrderId();
    errorLabel.setText("! " + error);
  }

  /**
   * Shows the form with any error, or the sell success screen once the order is filled. The
   * realized line says "gain" in green or "loss" in red.
   *
   * @param state the ticket's sell state
   */
  private void showSellState(SellState state) {
    SellConfirmation confirmation = state.confirmation();
    if (confirmation == null) {
      showError(state.error());
      cards.show(body, FORM_CARD);
      return;
    }
    soldLabel.setText("Sold " + confirmation.shares() + " " + confirmation.ticker()
        + " at the market price.");
    sellPriceValue.setText(Formatters.money(confirmation.pricePerShareCents()));
    proceedsValue.setText(Formatters.money(confirmation.proceedsCents()));
    sellCommissionValue.setText(Formatters.money(confirmation.commissionCents()));
    long gain = confirmation.realizedGainCents();
    gainTitle.setText(gain < 0 ? "Realized loss" : "Realized gain");
    gainValue.setText(Formatters.signedMoney(gain));
    gainValue.setForeground(gain < 0 ? Theme.DOWN : Theme.UP);
    sellCashAfterValue.setText(Formatters.money(confirmation.cashAfterCents()));
    sharesLeftValue.setText(Long.toString(confirmation.sharesLeft()));
    body.revalidate();
    body.repaint();
    cards.show(body, SELL_SUCCESS_CARD);
  }

  /**
   * Shows the form with any error, or the success screen once the order is filled.
   *
   * @param state the ticket's state
   */
  private void showState(BuyState state) {
    BuyConfirmation confirmation = state.confirmation();
    if (confirmation == null) {
      showError(state.error());
      showPreview(state.preview());
      cards.show(body, FORM_CARD);
      return;
    }
    boughtLabel.setText("Bought " + confirmation.shares() + " " + confirmation.ticker()
        + " at the market price.");
    priceValue.setText(Formatters.money(confirmation.pricePerShareCents()));
    commissionValue.setText(Formatters.money(confirmation.commissionCents()));
    totalCostValue.setText(Formatters.money(confirmation.totalCostCents()));
    cashAfterValue.setText(Formatters.money(confirmation.cashAfterCents()));
    // The values' widths changed, so the rows must be laid out again.
    body.revalidate();
    body.repaint();
    cards.show(body, SUCCESS_CARD);
  }

  /** Starts a new order: a new id, the old estimate hidden, and a new one asked for soon. */
  private void orderChanged() {
    orderId = newOrderId();
    showPreview(buyViewModel.getState().preview());
    previewTimer.restart();
  }

  /**
   * Prices the order on the form in the background. Package-private so tests can run it
   * without waiting for the timer.
   */
  void requestPreview() {
    previewTimer.stop();
    if (previewController == null) {
      return;
    }
    String ticker = tickerField.getText();
    long shares = parseShares(sharesField.getText());
    PreviewBuyController controller = previewController;
    lastPreview = new SwingWorker<>() {
      @Override
      protected Void doInBackground() {
        controller.execute(ticker, shares);
        return null;
      }
    };
    lastPreview.execute();
  }

  /**
   * Shows the estimate, but only if it prices the order now on the form; an estimate for an
   * order the user has since changed shows as {@link #NO_ESTIMATE}. On the Sell side the last
   * row is what the sale would bring in, after the fee, instead of what a buy would cost.
   *
   * @param preview the latest estimate, or {@code null} if there is none
   */
  private void showPreview(BuyPreview preview) {
    boolean current = preview != null
        && preview.ticker().equalsIgnoreCase(tickerField.getText().strip())
        && preview.shares() == parseShares(sharesField.getText());
    if (!current) {
      estimatedPriceValue.setText(NO_ESTIMATE);
      estimatedCommissionValue.setText(NO_ESTIMATE);
      estimatedTotalValue.setText(NO_ESTIMATE);
      return;
    }
    estimatedPriceValue.setText(Formatters.money(preview.pricePerShareCents()));
    estimatedCommissionValue.setText(Formatters.money(preview.commissionCents()));
    estimatedTotalValue.setText(Formatters.money(
        selling ? preview.estimatedProceedsCents() : preview.estimatedTotalCents()));
  }

  /**
   * Reads the shares field as a whole number.
   *
   * @param text what was typed
   * @return the number, or 0 if it isn't a whole number
   */
  private static long parseShares(String text) {
    try {
      return Long.parseLong(text.strip());
    } catch (NumberFormatException e) {
      return 0;
    }
  }

  private static String newOrderId() {
    return UUID.randomUUID().toString();
  }

  /**
   * Runs an action on the Swing thread: now if this is the Swing thread, otherwise soon. The
   * presenter updates the view model from the background buy, so redraws must be moved here.
   *
   * @param action what to run
   */
  private static void onSwingThread(Runnable action) {
    if (SwingUtilities.isEventDispatchThread()) {
      action.run();
    } else {
      SwingUtilities.invokeLater(action);
    }
  }
}
