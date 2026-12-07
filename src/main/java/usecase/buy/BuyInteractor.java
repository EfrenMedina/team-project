package usecase.buy;

import entity.Account;
import entity.CommissionPolicy;
import entity.IdGenerator;
import entity.JournalEntry;
import entity.JournalEntryFactory;
import entity.LedgerAccount;
import entity.LedgerBalance;
import entity.Money;
import entity.Order;
import entity.OrderException;
import entity.OrderSide;
import entity.Quote;
import entity.Trade;
import entity.User;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import usecase.shared.SessionHolder;
import usecase.shared.StockDataGateway;
import usecase.shared.StockDataUnavailableException;

/**
 * Buys shares at the current market price for the logged-in user. The steps run in this
 * order, and the first one that stops the buy is reported:
 *
 * <ol>
 *   <li>the order id is present, and wasn't used before (a repeat is reported as already
 *       processed, so a double click never buys twice);
 *   <li>a user is logged in and has an account;
 *   <li>the ticker isn't blank and the share amount is greater than zero;
 *   <li>a price is available for the stock;
 *   <li>the account has enough cash for the shares and the commission. If not, the order is
 *       saved as rejected, so its id can't be used again.
 * </ol>
 *
 * <p>If every step passes, the order, the trade, the position and the ledger entry are saved
 * together in one {@code executeTrade} call, and the presenter is told what was bought and the
 * cash left. If the store finds the order id taken at that point (two clicks arriving at the
 * same moment), the buy is reported as already processed and nothing is saved.
 */
public class BuyInteractor implements BuyInputBoundary {

  /** Shown when the ticket sent no order id. */
  public static final String MISSING_ORDER_ID =
      "Something went wrong with this order. Close the ticket and try again";

  /** Shown when nobody is logged in. */
  public static final String NOT_LOGGED_IN = "Please log in to buy shares";

  /** Shown when the logged-in user has no trading account. */
  public static final String NO_ACCOUNT = "Your trading account couldn't be found";

  /** Shown when no stock was chosen. */
  public static final String MISSING_TICKER = "Choose a stock to buy";

  /** Shown when the share amount is zero or less. */
  public static final String INVALID_AMOUNT = "Enter a number of shares greater than zero";

  /** Shown when the stock's price can't be fetched. */
  public static final String PRICE_UNAVAILABLE =
      "The price isn't available right now. Try again in a moment";

  /** Shown when the account's cash doesn't cover the shares and the commission. */
  public static final String NOT_ENOUGH_CASH = "Not enough cash for this order";

  /** Checks order ids, finds the account and its cash, and saves the buy. */
  private final BuyDataAccessInterface dataAccess;

  /** Receives the outcome: what was bought, why it failed, or that it was a repeat. */
  private final BuyOutputBoundary presenter;

  /** Gives the stock's current price. */
  private final StockDataGateway stockData;

  /** Says who is logged in. */
  private final SessionHolder sessionHolder;

  /** Gives ids to the new trade and journal entry. */
  private final IdGenerator idGenerator;

  /** Gives the time of the trade, so tests can fix it. */
  private final Clock clock;

  /** Decides the fee for each trade, which is booked as Commission expense. */
  private final CommissionPolicy commissionPolicy;

  /**
   * Creates the interactor.
   *
   * @param dataAccess where order ids are checked and the buy is saved
   * @param presenter receives the outcome
   * @param stockData gives the stock's current price
   * @param sessionHolder says who is logged in
   * @param idGenerator gives ids to the new trade and journal entry
   * @param clock gives the time of the trade
   * @param commissionPolicy decides the fee for each trade
   * @throws NullPointerException if any argument is null
   */
  public BuyInteractor(
      BuyDataAccessInterface dataAccess,
      BuyOutputBoundary presenter,
      StockDataGateway stockData,
      SessionHolder sessionHolder,
      IdGenerator idGenerator,
      Clock clock,
      CommissionPolicy commissionPolicy) {
    this.dataAccess = Objects.requireNonNull(dataAccess, "dataAccess");
    this.presenter = Objects.requireNonNull(presenter, "presenter");
    this.stockData = Objects.requireNonNull(stockData, "stockData");
    this.sessionHolder = Objects.requireNonNull(sessionHolder, "sessionHolder");
    this.idGenerator = Objects.requireNonNull(idGenerator, "idGenerator");
    this.clock = Objects.requireNonNull(clock, "clock");
    this.commissionPolicy = Objects.requireNonNull(commissionPolicy, "commissionPolicy");
  }

  /**
   * Runs the checks in order and either saves the buy and reports success, reports that the
   * order id was already used, or reports the first check that failed. Exactly one
   * {@link BuyOutputBoundary} method is called.
   *
   * @param inputData what the user entered on the trade ticket
   */
  @Override
  public void execute(BuyInputData inputData) {
    // 1. Duplicate check first: a repeated id gets the same answer, without re-running.
    String orderId = inputData.orderId();
    if (orderId == null || orderId.isBlank()) {
      presenter.prepareFailView(MISSING_ORDER_ID);
      return;
    }
    if (dataAccess.existsByOrderId(orderId)) {
      presenter.prepareAlreadyProcessedView();
      return;
    }

    // 2. Who is buying.
    Optional<User> user = sessionHolder.currentUser();
    if (user.isEmpty()) {
      presenter.prepareFailView(NOT_LOGGED_IN);
      return;
    }
    String userId = user.get().id();
    Optional<Account> account = dataAccess.findAccountByUserId(userId);
    if (account.isEmpty()) {
      presenter.prepareFailView(NO_ACCOUNT);
      return;
    }
    String accountId = account.get().getId();

    // 3. The authoritative input checks; the ticket's own checks are only for quick feedback.
    String ticker = normalise(inputData.ticker());
    if (ticker.isEmpty()) {
      presenter.prepareFailView(MISSING_TICKER);
      return;
    }
    Order order = new Order(orderId, accountId, ticker);
    order.setSide(OrderSide.BUY);
    try {
      order.setAmount(inputData.amount());
    } catch (OrderException e) {
      presenter.prepareFailView(INVALID_AMOUNT);
      return;
    }

    // 4. The current price.
    Quote quote;
    try {
      quote = stockData.getQuote(ticker);
    } catch (StockDataUnavailableException e) {
      showIfStillLoggedIn(userId, () -> presenter.prepareFailView(PRICE_UNAVAILABLE));
      return;
    }

    // 5. The cash check. Cash is never stored; it is calculated from the ledger.
    Instant now = clock.instant();
    Trade trade = new Trade(ticker, OrderSide.BUY, inputData.amount(), quote.price(), now,
        accountId, idGenerator.nextId());
    Money commission = commissionPolicy.commissionFor(trade.quantity(), trade.pricePerShare());
    Money totalCost = trade.total().add(commission);
    Money cash = LedgerBalance.balanceOf(
        LedgerAccount.CASH, dataAccess.findJournalEntries(accountId));
    if (cash.compareTo(totalCost) < 0) {
      // Saved as rejected so the order history shows it and its id is used up.
      order.rejectOrder();
      try {
        dataAccess.saveRejectedOrder(order);
      } catch (DuplicateOrderException e) {
        showIfStillLoggedIn(userId, presenter::prepareAlreadyProcessedView);
        return;
      }
      showIfStillLoggedIn(userId, () -> presenter.prepareFailView(NOT_ENOUGH_CASH));
      return;
    }

    // 6. Fill the order and save everything together.
    order.fillOrder();
    JournalEntry entry = JournalEntryFactory.forBuy(idGenerator.nextId(), now, trade, commission);
    try {
      dataAccess.executeTrade(order, trade, entry);
    } catch (DuplicateOrderException e) {
      // Another click with the same id was saved between step 1 and here.
      showIfStillLoggedIn(userId, presenter::prepareAlreadyProcessedView);
      return;
    }

    BuyOutputData bought = new BuyOutputData(
        ticker, trade.quantity(), trade.pricePerShare(), totalCost, commission,
        cash.subtract(totalCost));
    showIfStillLoggedIn(userId, () -> presenter.prepareSuccessView(bought));
  }

  /**
   * Shows a result, unless the user who placed the order has logged out (or someone else has
   * logged in) while the price was fetched; it would then appear on the next user's screen.
   * The order is still saved or rejected as usual.
   *
   * @param userId the user who placed the order
   * @param show the presenter call to make
   */
  private void showIfStillLoggedIn(String userId, Runnable show) {
    if (sessionHolder.isCurrentUser(userId)) {
      show.run();
    }
  }

  /**
   * Returns the ticker without surrounding spaces and in upper case, the way stocks are
   * stored.
   *
   * @param ticker the ticker as entered, possibly null
   * @return the cleaned-up ticker, or an empty string if none was entered
   */
  private static String normalise(String ticker) {
    if (ticker == null) {
      return "";
    }
    // Locale.ROOT gives the same result on every computer.
    return ticker.strip().toUpperCase(Locale.ROOT);
  }
}
