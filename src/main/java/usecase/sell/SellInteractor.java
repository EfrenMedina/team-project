package usecase.sell;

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
import entity.Position;
import entity.Quote;
import entity.RealizedSales;
import entity.Trade;
import entity.TradeException;
import entity.User;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import usecase.buy.DuplicateOrderException;
import usecase.shared.SessionHolder;
import usecase.shared.StockDataGateway;
import usecase.shared.StockDataUnavailableException;
import usecase.tradehistory.TradeHistoryFilter;

/**
 * Sells shares at the current market price for the logged-in user. It mirrors the buy use
 * case, and the steps run in this order, the first one that stops the sell being reported:
 *
 * <ol>
 *   <li>the order id is present, and wasn't used before (a repeat is reported as already
 *       processed, so a double click never sells twice);
 *   <li>a user is logged in and has an account;
 *   <li>the ticker isn't blank and the share amount is greater than zero;
 *   <li>a price is available for the stock;
 *   <li>the account holds at least that many shares;
 *   <li>the sale and the account's cash cover the commission, which only matters when the
 *       commission is more than the sale brings in.
 * </ol>
 *
 * <p>When either of the last two fails, the order is saved as rejected, so its id can't be
 * used again.
 *
 * <p>If every step passes, the cost of the shares sold is worked out once, at the position's
 * average cost, and put in the sale's ledger entry. The order, the trade and that entry are
 * saved together in one {@code executeTrade} call, and the store takes exactly the entry's
 * cost off the position, so the books match the holdings even if more shares were bought
 * while the sale was running. The commission comes from the same {@link CommissionPolicy} as
 * buying, and is booked as Commission expense, not taken off the realized gain. The presenter
 * is told what was sold, the fee, the realized gain or loss, and the cash and shares left,
 * read back from the store after saving.
 */
public class SellInteractor implements SellInputBoundary {

  /** Shown when the ticket sent no order id. */
  public static final String MISSING_ORDER_ID =
      "Something went wrong with this order. Close the ticket and try again";

  /** Shown when nobody is logged in. */
  public static final String NOT_LOGGED_IN = "Please log in to sell shares";

  /** Shown when the logged-in user has no trading account. */
  public static final String NO_ACCOUNT = "Your trading account couldn't be found";

  /** Shown when no stock was chosen. */
  public static final String MISSING_TICKER = "Choose a stock to sell";

  /** Shown when the share amount is zero or less. */
  public static final String INVALID_AMOUNT = "Enter a number of shares greater than zero";

  /** Shown when the stock's price can't be fetched. */
  public static final String PRICE_UNAVAILABLE =
      "The price isn't available right now. Try again in a moment";

  /** Shown when another sale of the same stock was saved while this one was running. */
  public static final String SHARES_CHANGED =
      "Your shares changed while this order was sent. Check your holdings and try again";

  /** Shown when the commission is more than the sale and the account's cash together. */
  public static final String NOT_ENOUGH_CASH_FOR_COMMISSION =
      "Not enough cash to cover the commission on this sale";

  /** Checks order ids, finds the account, its positions and its cash, and saves the sell. */
  private final SellDataAccessInterface dataAccess;

  /** Receives the outcome: what was sold, why it failed, or that it was a repeat. */
  private final SellOutputBoundary presenter;

  /** Gives the stock's current price. */
  private final StockDataGateway stockData;

  /** Says who is logged in. */
  private final SessionHolder sessionHolder;

  /** Gives ids to the new trade and journal entry. */
  private final IdGenerator idGenerator;

  /** Gives the time of the trade, so tests can fix it. */
  private final Clock clock;

  /** Decides the fee for each trade, the same policy the buy use case uses. */
  private final CommissionPolicy commissionPolicy;

  /**
   * Creates the interactor.
   *
   * @param dataAccess where order ids are checked and the sell is saved
   * @param presenter receives the outcome
   * @param stockData gives the stock's current price
   * @param sessionHolder says who is logged in
   * @param idGenerator gives ids to the new trade and journal entry
   * @param clock gives the time of the trade
   * @param commissionPolicy decides the fee for each trade
   * @throws NullPointerException if any argument is null
   */
  public SellInteractor(
      SellDataAccessInterface dataAccess,
      SellOutputBoundary presenter,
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
   * Builds the message for a sell of more shares than the account holds.
   *
   * @param held how many shares the account holds
   * @param ticker the stock, in upper case
   * @return the message to show
   */
  public static String notEnoughShares(long held, String ticker) {
    if (held == 0) {
      return "You don't own any shares of " + ticker;
    }
    return "You only own " + held + (held == 1 ? " share of " : " shares of ") + ticker;
  }

  /**
   * Runs the checks in order and either saves the sell and reports success, reports that the
   * order id was already used, or reports the first check that failed. Exactly one
   * {@link SellOutputBoundary} method is called.
   *
   * @param inputData what the user entered on the trade ticket
   */
  @Override
  public void execute(SellInputData inputData) {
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

    // 2. Who is selling.
    Optional<User> user = sessionHolder.currentUser();
    if (user.isEmpty()) {
      presenter.prepareFailView(NOT_LOGGED_IN);
      return;
    }
    String userId = user.get().id();
    Optional<Account> found = dataAccess.findAccountByUserId(userId);
    if (found.isEmpty()) {
      presenter.prepareFailView(NO_ACCOUNT);
      return;
    }
    Account account = found.get();
    String accountId = account.getId();

    // 3. The authoritative input checks; the ticket's own checks are only for quick feedback.
    String ticker = normalise(inputData.ticker());
    if (ticker.isEmpty()) {
      presenter.prepareFailView(MISSING_TICKER);
      return;
    }
    Order order = new Order(orderId, accountId, ticker);
    order.setSide(OrderSide.SELL);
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

    // 5. The shares check. Selling more than is held is rejected and saved as rejected.
    long amount = inputData.amount();
    Position position = account.getPosition(ticker);
    long held = position == null ? 0 : position.getQuantity();
    if (held < amount) {
      reject(userId, order, notEnoughShares(held, ticker));
      return;
    }

    // 6. The commission check. A fee larger than the sale is paid from cash, which can't go
    // below zero, the same rule as buying.
    Money commission = commissionPolicy.commissionFor(amount, quote.price());
    Money proceeds = quote.price().multiply(Math.toIntExact(amount));
    if (proceeds.compareTo(commission) < 0) {
      Money cash = LedgerBalance.balanceOf(
          LedgerAccount.CASH, dataAccess.findJournalEntries(accountId));
      if (cash.add(proceeds).compareTo(commission) < 0) {
        reject(userId, order, NOT_ENOUGH_CASH_FOR_COMMISSION);
        return;
      }
    }

    // 7. Work out the cost of the shares sold, once, on a copy, so the stored position only
    // changes when it is saved. The store takes this same cost off, read from the entry.
    Money costRemoved =
        new Position(ticker, held, position.getTotalCost()).removeShares(amount);
    Instant now = clock.instant();
    Trade trade = new Trade(
        ticker, OrderSide.SELL, amount, quote.price(), now, accountId, idGenerator.nextId());
    JournalEntry entry =
        JournalEntryFactory.forSell(idGenerator.nextId(), now, trade, costRemoved, commission);

    // 8. Fill the order and save everything together.
    order.fillOrder();
    try {
      dataAccess.executeTrade(order, trade, entry);
    } catch (DuplicateOrderException e) {
      // Another click with the same id was saved between step 1 and here.
      showIfStillLoggedIn(userId, presenter::prepareAlreadyProcessedView);
      return;
    } catch (TradeException e) {
      // The shares changed between step 5 and here (another sale), so the cost no longer
      // fits; nothing was saved.
      showIfStillLoggedIn(userId, () -> presenter.prepareFailView(SHARES_CHANGED));
      return;
    }

    // Read back what was saved, which includes anything that happened in the meantime.
    List<JournalEntry> entries = dataAccess.findJournalEntries(accountId);
    Money cashAfter = LedgerBalance.balanceOf(LedgerAccount.CASH, entries);
    // The gain after this sale's commission and the buy commissions of the shares sold, the
    // same number the realized gains report shows.
    Money gain = proceeds.subtract(costRemoved).subtract(commission);
    for (RealizedSales.Sale sale : RealizedSales.of(dataAccess.findTrades(
        new TradeHistoryFilter(accountId, ticker, null, null)), entries)) {
      if (sale.trade().id().equals(trade.id())) {
        gain = sale.gainAfterFees();
      }
    }
    long sharesLeft = dataAccess.findAccountByUserId(userId)
        .map(saved -> saved.getTotalTicketHeld(ticker))
        .orElse(0L);
    SellOutputData sold = new SellOutputData(
        ticker, amount, trade.pricePerShare(), proceeds, commission, costRemoved,
        gain, cashAfter, sharesLeft);
    showIfStillLoggedIn(userId, () -> presenter.prepareSuccessView(sold));
  }

  /**
   * Saves the order as rejected, so the order history shows it and its id is used up, then
   * reports why if the user who placed it is still logged in.
   */
  private void reject(String userId, Order order, String reason) {
    order.rejectOrder();
    try {
      dataAccess.saveRejectedOrder(order);
    } catch (DuplicateOrderException e) {
      showIfStillLoggedIn(userId, presenter::prepareAlreadyProcessedView);
      return;
    }
    showIfStillLoggedIn(userId, () -> presenter.prepareFailView(reason));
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
