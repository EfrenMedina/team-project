package usecase.sell;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dataaccess.InMemorySessionHolder;
import dataaccess.InMemoryUserDataAccessObject;
import entity.Account;
import entity.CommissionPolicy;
import entity.CompanyProfile;
import entity.FlatFeeCommission;
import entity.IdGenerator;
import entity.JournalEntry;
import entity.JournalEntryFactory;
import entity.LedgerAccount;
import entity.LedgerBalance;
import entity.Money;
import entity.Order;
import entity.OrderSide;
import entity.PricePoint;
import entity.Quote;
import entity.Stock;
import entity.Trade;
import entity.TradeException;
import entity.User;
import entity.ZeroCommission;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import usecase.buy.DuplicateOrderException;
import usecase.shared.StockDataGateway;
import usecase.shared.StockDataUnavailableException;
import usecase.tradehistory.TradeHistoryFilter;

class SellInteractorTest {

  private static final Instant NOW = Instant.parse("2026-12-01T14:30:00Z");

  private final InMemoryUserDataAccessObject dataAccess = new InMemoryUserDataAccessObject();

  private final InMemorySessionHolder session = new InMemorySessionHolder();

  private final RecordingPresenter presenter = new RecordingPresenter();

  private final StubStockData stockData = new StubStockData();

  private final SellInteractor interactor = interactorWith(dataAccess);

  // ---- Main flow ----

  @Test
  void execute_sellPartAtGain_sellsAndReportsTheNumbers() {
    // Inputs: 10 AAPL bought at $150, now $170
    logInWithCash("10000.00");
    holdShares("AAPL", 10, "150.00");
    stockData.price = Money.of("170.00");

    // Action
    interactor.execute(new SellInputData("order-1", "AAPL", 5));

    // Assertion
    assertEquals(List.of("success"), presenter.calls);
    assertEquals(new SellOutputData("AAPL", 5, Money.of("170.00"), Money.of("850.00"),
        Money.ZERO, Money.of("750.00"), Money.of("100.00"), Money.of("9350.00"), 5),
        presenter.success);
    assertEquals(5L, account().getTotalTicketHeld("AAPL"));
    assertEquals(Money.of("750.00"), account().getPosition("AAPL").getTotalCost());
    assertTrue(dataAccess.existsByOrderId("order-1"));
  }

  @Test
  void execute_sellAtGain_postsTheGainToTheLedger() {
    // Inputs
    logInWithCash("10000.00");
    holdShares("AAPL", 10, "150.00");
    stockData.price = Money.of("170.00");

    // Action
    interactor.execute(new SellInputData("order-1", "AAPL", 5));

    // Assertion
    List<JournalEntry> entries = dataAccess.findJournalEntries("acc-1");
    assertEquals(Money.of("100.00"),
        LedgerBalance.balanceOf(LedgerAccount.REALIZED_GAINS, entries));
    assertEquals(Money.of("750.00"),
        LedgerBalance.balanceOf(LedgerAccount.INVESTMENTS_AT_COST, entries));
    assertEquals(LedgerBalance.balanceOf(LedgerAccount.CASH, entries),
        presenter.success.cashAfter());
  }

  @Test
  void execute_sellAtLoss_reportsAndPostsTheLoss() {
    // Inputs: 10 AAPL bought at $150, now $140
    logInWithCash("10000.00");
    holdShares("AAPL", 10, "150.00");
    stockData.price = Money.of("140.00");

    // Action
    interactor.execute(new SellInputData("order-1", "AAPL", 5));

    // Assertion
    assertEquals(Money.of("-50.00"), presenter.success.realizedGain());
    assertEquals(Money.of("-50.00"), LedgerBalance.balanceOf(
        LedgerAccount.REALIZED_GAINS, dataAccess.findJournalEntries("acc-1")));
    assertEquals(Money.of("9200.00"), presenter.success.cashAfter());
  }

  @Test
  void execute_sellWholePosition_closesIt() {
    // Inputs
    logInWithCash("10000.00");
    holdShares("AAPL", 10, "150.00");

    // Action
    interactor.execute(new SellInputData("order-1", "AAPL", 10));

    // Assertion
    assertEquals(List.of("success"), presenter.calls);
    assertEquals(0, presenter.success.sharesLeft());
    assertNull(account().getPosition("AAPL"));
    assertEquals(0L, account().getTotalTicketHeld("AAPL"));
    assertEquals(Money.ZERO, LedgerBalance.balanceOf(
        LedgerAccount.INVESTMENTS_AT_COST, dataAccess.findJournalEntries("acc-1")));
  }

  @Test
  void execute_averageCost_usesTheBlendedCostOfEveryBuy() {
    // Inputs: 10 at $100 and 10 at $120, so $110 each
    logInWithCash("10000.00");
    holdShares("AAPL", 10, "100.00");
    holdShares("AAPL", 10, "120.00");
    stockData.price = Money.of("150.00");

    // Action
    interactor.execute(new SellInputData("order-1", "AAPL", 5));

    // Assertion
    assertEquals(Money.of("550.00"), presenter.success.costRemoved());
    assertEquals(Money.of("200.00"), presenter.success.realizedGain());
  }

  @Test
  void execute_lowercaseTickerWithSpaces_sellsTheStock() {
    // Inputs
    logInWithCash("10000.00");
    holdShares("AAPL", 10, "150.00");

    // Action
    interactor.execute(new SellInputData("order-1", "  aapl ", 1));

    // Assertion
    assertEquals("AAPL", presenter.success.ticker());
    assertEquals("AAPL", stockData.lastTicker);
  }

  // ---- Not enough shares ----

  @Test
  void execute_moreThanHeld_rejectsAndChangesNothing() {
    // Inputs
    logInWithCash("10000.00");
    holdShares("AAPL", 5, "150.00");
    final Money cashBefore = cash();

    // Action
    interactor.execute(new SellInputData("order-1", "AAPL", 6));

    // Assertion
    assertEquals(List.of("fail"), presenter.calls);
    assertEquals("You only own 5 shares of AAPL", presenter.error);
    assertEquals(5L, account().getTotalTicketHeld("AAPL"));
    assertEquals(cashBefore, cash());
    // Saved as rejected, so the id is used up
    assertTrue(dataAccess.existsByOrderId("order-1"));
  }

  @Test
  void execute_tickerNotHeld_rejects() {
    // Inputs
    logInWithCash("10000.00");
    holdShares("AAPL", 5, "150.00");

    // Action
    interactor.execute(new SellInputData("order-1", "MSFT", 1));

    // Assertion
    assertEquals("You don't own any shares of MSFT", presenter.error);
    assertTrue(dataAccess.existsByOrderId("order-1"));
  }

  @Test
  void execute_rejectedIdSentAgain_isAlreadyProcessed() {
    // Inputs
    logInWithCash("10000.00");
    interactor.execute(new SellInputData("order-1", "AAPL", 1));

    // Action
    interactor.execute(new SellInputData("order-1", "AAPL", 1));

    // Assertion
    assertEquals(List.of("fail", "alreadyProcessed"), presenter.calls);
  }

  @Test
  void notEnoughShares_oneShare_isSingular() {
    // Action / Assertion
    assertEquals("You only own 1 share of AAPL", SellInteractor.notEnoughShares(1, "AAPL"));
  }

  // ---- Repeats ----

  @Test
  void execute_sameOrderIdTwice_sellsOnce() {
    // Inputs
    logInWithCash("10000.00");
    holdShares("AAPL", 10, "150.00");

    // Action
    interactor.execute(new SellInputData("order-1", "AAPL", 2));
    interactor.execute(new SellInputData("order-1", "AAPL", 2));

    // Assertion
    assertEquals(List.of("success", "alreadyProcessed"), presenter.calls);
    assertEquals(8L, account().getTotalTicketHeld("AAPL"));
  }

  @Test
  void execute_storeFindsTheIdTakenWhenSaving_isAlreadyProcessed() {
    // Inputs
    logInWithCash("10000.00");
    holdShares("AAPL", 10, "150.00");
    SellInteractor racing = interactorWith(new FailingStore(new DuplicateOrderException("x")));

    // Action
    racing.execute(new SellInputData("order-1", "AAPL", 2));

    // Assertion
    assertEquals(List.of("alreadyProcessed"), presenter.calls);
  }

  @Test
  void execute_storeFindsTheIdTakenWhenSavingRejection_isAlreadyProcessed() {
    // Inputs: selling more than is held, while another click with the same id is saved
    logInWithCash("10000.00");
    holdShares("AAPL", 5, "150.00");
    SellInteractor racing = interactorWith(new FailingStore(new DuplicateOrderException("x")));

    // Action
    racing.execute(new SellInputData("order-1", "AAPL", 6));

    // Assertion
    assertEquals(List.of("alreadyProcessed"), presenter.calls);
  }

  @Test
  void execute_sharesSoldElsewhereWhileSaving_failsWithoutSaving() {
    // Inputs
    logInWithCash("10000.00");
    holdShares("AAPL", 10, "150.00");
    SellInteractor racing = interactorWith(new FailingStore(new TradeException(
        TradeException.Reason.SELL_LESS_THAN_HELD, "Seller does not hold enough stocks")));

    // Action
    racing.execute(new SellInputData("order-1", "AAPL", 2));

    // Assertion
    assertEquals(List.of("fail"), presenter.calls);
    assertEquals(SellInteractor.SHARES_CHANGED, presenter.error);
    assertEquals(10L, account().getTotalTicketHeld("AAPL"));
  }

  @Test
  void execute_buyWhileSaleIsRunning_booksStillMatchHoldings() {
    // Inputs: 10 AAPL at $150. While the sale of 5 runs, 10 more are bought at $200.
    logInWithCash("10000.00");
    holdShares("AAPL", 10, "150.00");
    stockData.price = Money.of("170.00");
    SellInteractor racing = interactorWith(new BuyBeforeSavingStore("AAPL", 10, "200.00"));

    // Action
    racing.execute(new SellInputData("order-1", "AAPL", 5));

    // Assertion: the cost recorded is the one worked out at the start, 5 x $150
    assertEquals(List.of("success"), presenter.calls);
    assertEquals(Money.of("750.00"), presenter.success.costRemoved());
    // The position lost exactly that cost: $1,500 + $2,000 - $750
    assertEquals(15L, account().getTotalTicketHeld("AAPL"));
    assertEquals(Money.of("2750.00"), account().getPosition("AAPL").getTotalCost());
    // ...so the ledger's Investments at cost equals what is held
    assertEquals(account().getPosition("AAPL").getTotalCost(), LedgerBalance.balanceOf(
        LedgerAccount.INVESTMENTS_AT_COST, dataAccess.findJournalEntries("acc-1")));
    // The numbers shown are read back after saving, so they include the other buy
    assertEquals(15, presenter.success.sharesLeft());
    assertEquals(cash(), presenter.success.cashAfter());
    assertEquals(Money.of("7350.00"), presenter.success.cashAfter());
  }

  // ---- Other failures ----

  @Test
  void execute_notLoggedIn_fails() {
    // Action
    interactor.execute(new SellInputData("order-1", "AAPL", 1));

    // Assertion
    assertEquals(List.of("fail"), presenter.calls);
    assertEquals(SellInteractor.NOT_LOGGED_IN, presenter.error);
  }

  @Test
  void execute_noAccount_fails() {
    // Inputs
    session.start(new User("user-9", "nobody", "hash"));

    // Action
    interactor.execute(new SellInputData("order-1", "AAPL", 1));

    // Assertion
    assertEquals(SellInteractor.NO_ACCOUNT, presenter.error);
  }

  @Test
  void execute_blankTicker_fails() {
    // Inputs
    logInWithCash("10000.00");

    // Action
    interactor.execute(new SellInputData("order-1", " ", 1));
    interactor.execute(new SellInputData("order-2", null, 1));

    // Assertion
    assertEquals(List.of("fail", "fail"), presenter.calls);
    assertEquals(SellInteractor.MISSING_TICKER, presenter.error);
  }

  @Test
  void execute_zeroOrNegativeShares_fails() {
    // Inputs
    logInWithCash("10000.00");
    holdShares("AAPL", 10, "150.00");

    // Action
    interactor.execute(new SellInputData("order-1", "AAPL", 0));
    interactor.execute(new SellInputData("order-2", "AAPL", -3));

    // Assertion
    assertEquals(List.of("fail", "fail"), presenter.calls);
    assertEquals(SellInteractor.INVALID_AMOUNT, presenter.error);
    assertEquals(10L, account().getTotalTicketHeld("AAPL"));
  }

  @Test
  void execute_priceUnavailable_failsAndSavesNothing() {
    // Inputs
    logInWithCash("10000.00");
    holdShares("AAPL", 10, "150.00");
    stockData.available = false;

    // Action
    interactor.execute(new SellInputData("order-1", "AAPL", 1));

    // Assertion
    assertEquals(SellInteractor.PRICE_UNAVAILABLE, presenter.error);
    assertFalse(dataAccess.existsByOrderId("order-1"));
    assertEquals(10L, account().getTotalTicketHeld("AAPL"));
  }

  @Test
  void execute_blankOrMissingOrderId_fails() {
    // Inputs
    logInWithCash("10000.00");

    // Action
    interactor.execute(new SellInputData(" ", "AAPL", 1));
    interactor.execute(new SellInputData(null, "AAPL", 1));

    // Assertion
    assertEquals(List.of("fail", "fail"), presenter.calls);
    assertEquals(SellInteractor.MISSING_ORDER_ID, presenter.error);
  }

  @Test
  void constructor_nullArgument_throws() {
    // Action / Assertion
    Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    assertThrows(NullPointerException.class, () -> new SellInteractor(
        null, presenter, stockData, session, counter(), clock, new ZeroCommission()));
    assertThrows(NullPointerException.class, () -> new SellInteractor(
        dataAccess, presenter, stockData, session, counter(), clock, null));
  }

  // ---- Commission ----

  @Test
  void execute_flatFee_chargesTheFeeAndTakesItOffTheGain() {
    // Inputs: 10 AAPL bought at $150, now $170, and the usual $4.95 fee
    logInWithCash("10000.00");
    holdShares("AAPL", 10, "150.00");
    stockData.price = Money.of("170.00");
    SellInteractor flatFee = interactorWith(dataAccess, new FlatFeeCommission());

    // Action
    flatFee.execute(new SellInputData("order-1", "AAPL", 5));

    // Assertion: cash gets the proceeds less the fee; the gain is proceeds less cost less fee
    assertEquals(new SellOutputData("AAPL", 5, Money.of("170.00"), Money.of("850.00"),
        Money.of("4.95"), Money.of("750.00"), Money.of("95.05"), Money.of("9345.05"), 5),
        presenter.success);
    assertEquals(Money.of("9345.05"), cash());
    assertEquals(Money.of("4.95"), LedgerBalance.balanceOf(
        LedgerAccount.COMMISSION_EXPENSE, dataAccess.findJournalEntries("acc-1")));
  }

  @Test
  void execute_feeMoreThanSaleButCashCoversIt_sells() {
    // Inputs: $100 cash and one $1 share, so the $4.95 fee is paid partly from cash
    logInWithCash("101.00");
    holdShares("PNNY", 1, "1.00");
    stockData.price = Money.of("1.00");
    SellInteractor flatFee = interactorWith(dataAccess, new FlatFeeCommission());

    // Action
    flatFee.execute(new SellInputData("order-1", "PNNY", 1));

    // Assertion
    assertEquals(List.of("success"), presenter.calls);
    assertEquals(Money.of("96.05"), cash());
  }

  @Test
  void execute_feeMoreThanSaleAndCash_rejectsAndChangesNothing() {
    // Inputs: no cash left and one $1 share, so the $4.95 fee can't be paid
    logInWithCash("1.00");
    holdShares("PNNY", 1, "1.00");
    stockData.price = Money.of("1.00");
    SellInteractor flatFee = interactorWith(dataAccess, new FlatFeeCommission());

    // Action
    flatFee.execute(new SellInputData("order-1", "PNNY", 1));

    // Assertion: saved as rejected, so the id is used up
    assertEquals(List.of("fail"), presenter.calls);
    assertEquals(SellInteractor.NOT_ENOUGH_CASH_FOR_COMMISSION, presenter.error);
    assertEquals(1L, account().getTotalTicketHeld("PNNY"));
    assertEquals(Money.ZERO, cash());
    assertTrue(dataAccess.existsByOrderId("order-1"));
  }

  // ---- Logging out while the price loads ----

  @Test
  void execute_loggedOutWhilePriceLoads_sellsButPresentsNothing() {
    // Inputs
    logInWithCash("10000.00");
    holdShares("AAPL", 10, "150.00");
    stockData.whileFetching = session::clear;

    // Action
    interactor.execute(new SellInputData("order-1", "AAPL", 5));

    // Assertion: the order Alice placed still goes through, but nothing reaches the screen
    assertEquals(List.of(), presenter.calls);
    assertEquals(5L, account().getTotalTicketHeld("AAPL"));
  }

  @Test
  void execute_moreThanHeldAndOtherUserLoggedIn_presentsNothing() {
    // Inputs
    logInWithCash("10000.00");
    holdShares("AAPL", 5, "150.00");
    stockData.whileFetching = () -> session.start(new User("user-2", "bob", "hash"));

    // Action
    interactor.execute(new SellInputData("order-1", "AAPL", 6));

    // Assertion: Bob doesn't see how many shares Alice owns
    assertEquals(List.of(), presenter.calls);
    assertTrue(dataAccess.existsByOrderId("order-1"));
  }

  // ---- Helpers ----

  private SellInteractor interactorWith(SellDataAccessInterface store) {
    return interactorWith(store, new ZeroCommission());
  }

  private SellInteractor interactorWith(SellDataAccessInterface store, CommissionPolicy policy) {
    return new SellInteractor(
        store, presenter, stockData, session, counter(), Clock.fixed(NOW, ZoneOffset.UTC),
        policy);
  }

  /** Saves user-1 with account acc-1 and the given opening cash, and logs them in. */
  private void logInWithCash(String cash) {
    User user = new User("user-1", "alice", "hash");
    dataAccess.saveNewUser(user, new Account("acc-1", "user-1"),
        JournalEntryFactory.forOpeningDeposit("entry-0", "acc-1", NOW, Money.of(cash)));
    session.start(user);
  }

  private int bought;

  /** Saves a filled buy for acc-1, the way the buy use case does. */
  private void holdShares(String ticker, long quantity, String price) {
    bought++;
    Order order = new Order("buy-" + bought, "acc-1", ticker);
    order.setSide(OrderSide.BUY);
    order.setAmount(quantity);
    order.fillOrder();
    Trade trade = new Trade(
        ticker, OrderSide.BUY, quantity, Money.of(price), NOW, "acc-1", "bt-" + bought);
    dataAccess.executeTrade(order, trade,
        JournalEntryFactory.forBuy("be-" + bought, NOW, trade, Money.ZERO));
  }

  private Account account() {
    return dataAccess.findAccountByUserId("user-1").orElseThrow();
  }

  private Money cash() {
    return LedgerBalance.balanceOf(LedgerAccount.CASH, dataAccess.findJournalEntries("acc-1"));
  }

  /** Gives ids id-1, id-2, and so on, so tests are repeatable. */
  private static IdGenerator counter() {
    int[] next = {0};
    return () -> "id-" + ++next[0];
  }

  /** Reads from the real store, but throws the given exception when saving the sell. */
  private final class FailingStore implements SellDataAccessInterface {
    private final RuntimeException failure;

    FailingStore(RuntimeException failure) {
      this.failure = failure;
    }

    @Override
    public boolean existsByOrderId(String orderId) {
      return dataAccess.existsByOrderId(orderId);
    }

    @Override
    public Optional<Account> findAccountByUserId(String userId) {
      return dataAccess.findAccountByUserId(userId);
    }

    @Override
    public List<JournalEntry> findJournalEntries(String accountId) {
      return dataAccess.findJournalEntries(accountId);
    }

    @Override
    public List<Trade> findTrades(TradeHistoryFilter filter) {
      return dataAccess.findTrades(filter);
    }

    @Override
    public void executeTrade(Order order, Trade trade, JournalEntry journalEntry) {
      throw failure;
    }

    @Override
    public void saveRejectedOrder(Order order) {
      throw failure;
    }
  }

  /** The real store, but another buy of the same stock is saved just before the sale. */
  private final class BuyBeforeSavingStore implements SellDataAccessInterface {
    private final String ticker;
    private final long quantity;
    private final String price;

    BuyBeforeSavingStore(String ticker, long quantity, String price) {
      this.ticker = ticker;
      this.quantity = quantity;
      this.price = price;
    }

    @Override
    public boolean existsByOrderId(String orderId) {
      return dataAccess.existsByOrderId(orderId);
    }

    @Override
    public Optional<Account> findAccountByUserId(String userId) {
      // A copy, like the SQLite store returns, so the sale works from what was held then.
      Account saved = dataAccess.findAccountByUserId(userId).orElseThrow();
      List<entity.Position> positions = new ArrayList<>();
      for (String held : saved.getAllPositions().keySet()) {
        entity.Position position = saved.getPosition(held);
        positions.add(new entity.Position(
            held, position.getQuantity(), position.getTotalCost()));
      }
      return Optional.of(new Account(saved.getId(), userId, positions));
    }

    @Override
    public List<JournalEntry> findJournalEntries(String accountId) {
      return dataAccess.findJournalEntries(accountId);
    }

    @Override
    public List<Trade> findTrades(TradeHistoryFilter filter) {
      return dataAccess.findTrades(filter);
    }

    @Override
    public void executeTrade(Order order, Trade trade, JournalEntry journalEntry) {
      holdShares(ticker, quantity, price);
      dataAccess.executeTrade(order, trade, journalEntry);
    }

    @Override
    public void saveRejectedOrder(Order order) {
      dataAccess.saveRejectedOrder(order);
    }
  }

  /** Records which output method was called, and with what. */
  private static final class RecordingPresenter implements SellOutputBoundary {
    private final List<String> calls = new ArrayList<>();
    private SellOutputData success;
    private String error;

    @Override
    public void prepareSuccessView(SellOutputData outputData) {
      calls.add("success");
      success = outputData;
    }

    @Override
    public void prepareFailView(String message) {
      calls.add("fail");
      error = message;
    }

    @Override
    public void prepareAlreadyProcessedView() {
      calls.add("alreadyProcessed");
    }
  }

  /** Quotes every stock at {@code price}, or fails when {@code available} is false. */
  private static final class StubStockData implements StockDataGateway {
    /** Runs during each quote request, to change the session while the price loads. */
    private Runnable whileFetching = () -> { };
    private boolean available = true;
    private Money price = Money.of("150.00");
    private String lastTicker;

    @Override
    public Quote getQuote(String ticker) throws StockDataUnavailableException {
      whileFetching.run();
      lastTicker = ticker;
      if (!available) {
        throw new StockDataUnavailableException("Price service is down");
      }
      return new Quote(ticker, price, price, price, price, price, NOW);
    }

    @Override
    public List<Stock> search(String query) {
      throw new UnsupportedOperationException();
    }

    @Override
    public CompanyProfile getProfile(String ticker) {
      throw new UnsupportedOperationException();
    }

    @Override
    public List<PricePoint> getDailyHistory(String ticker, LocalDate from, LocalDate to) {
      throw new UnsupportedOperationException();
    }
  }
}
