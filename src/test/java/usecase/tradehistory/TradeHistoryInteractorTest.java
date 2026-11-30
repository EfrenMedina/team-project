package usecase.tradehistory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dataaccess.InMemorySessionHolder;
import entity.Account;
import entity.Money;
import entity.Trade;
import entity.User;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Tests for {@link TradeHistoryInteractor}. */
class TradeHistoryInteractorTest {

  /** Returns a fixed list of trades and remembers the filter it was given. */
  private static final class FakeDao implements TradeHistoryDataAccessInterface {
    private final List<Trade> toReturn = new ArrayList<>();
    private Optional<Account> account = Optional.of(new Account("acc-1", "u-1"));
    private TradeHistoryFilter lastFilter;
    private Runnable whileReading = () -> { };

    @Override
    public Optional<Account> findAccountByUserId(String userId) {
      return "u-1".equals(userId) ? account : Optional.empty();
    }

    @Override
    public List<Trade> findTrades(TradeHistoryFilter filter) {
      lastFilter = filter;
      whileReading.run();
      return toReturn;
    }
  }

  /** Records what the interactor sent. */
  private static final class RecordingPresenter implements TradeHistoryOutputBoundary {
    private TradeHistoryOutputData success;
    private String failure;

    @Override
    public void prepareSuccessView(TradeHistoryOutputData outputData) {
      success = outputData;
    }

    @Override
    public void prepareFailView(String message) {
      failure = message;
    }
  }

  private final FakeDao dao = new FakeDao();
  private final RecordingPresenter presenter = new RecordingPresenter();
  private final InMemorySessionHolder session = new InMemorySessionHolder();
  private final TradeHistoryInteractor interactor =
      new TradeHistoryInteractor(dao, presenter, session);

  @Test
  void execute_noFilters_presentsTradesNewestFirst() {
    logIn();
    dao.toReturn.add(trade("AAPL", Instant.parse("2026-11-01T10:00:00Z")));
    dao.toReturn.add(trade("MSFT", Instant.parse("2026-11-03T10:00:00Z")));
    dao.toReturn.add(trade("GOOGL", Instant.parse("2026-11-02T10:00:00Z")));

    interactor.execute(everything());

    List<TradeHistoryOutputData.Row> rows = presenter.success.rows();
    assertEquals(3, rows.size());
    assertEquals("MSFT", rows.get(0).ticker());
    assertEquals("GOOGL", rows.get(1).ticker());
    assertEquals("AAPL", rows.get(2).ticker());
  }

  @Test
  void execute_tradeWithNoTime_isListedLast() {
    logIn();
    dao.toReturn.add(trade("AAPL", null));
    dao.toReturn.add(trade("MSFT", Instant.parse("2026-11-03T10:00:00Z")));

    interactor.execute(everything());

    assertEquals("MSFT", presenter.success.rows().get(0).ticker());
    assertEquals("AAPL", presenter.success.rows().get(1).ticker());
  }

  @Test
  void execute_oneTrade_presentsTotalAsQuantityTimesPrice() {
    logIn();
    Trade trade = trade("AAPL", Instant.parse("2026-11-01T10:00:00Z"));
    dao.toReturn.add(trade);

    interactor.execute(everything());

    TradeHistoryOutputData.Row row = presenter.success.rows().get(0);
    assertEquals(trade.id(), row.id());
    assertEquals(10, row.quantity());
    assertEquals(price(), row.pricePerShare());
    assertEquals(trade.total(), row.total());
  }

  @Test
  void execute_loggedInUser_readsTradesOfTheirAccount() {
    logIn();

    interactor.execute(everything());

    assertEquals("acc-1", dao.lastFilter.accountId());
  }

  @Test
  void execute_lowercaseTickerWithSpaces_passesTrimmedUpperCaseTicker() {
    logIn();

    interactor.execute(new TradeHistoryInputData("  aapl ", null, null));

    assertEquals("AAPL", dao.lastFilter.ticker());
  }

  @Test
  void execute_blankTicker_passesNoTickerFilter() {
    logIn();

    interactor.execute(new TradeHistoryInputData("   ", null, null));

    assertNull(dao.lastFilter.ticker());
  }

  @Test
  void execute_dateRange_passesInclusiveUtcBounds() {
    logIn();

    interactor.execute(new TradeHistoryInputData(
        null, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30)));

    assertEquals(Instant.parse("2026-11-01T00:00:00Z"), dao.lastFilter.from());
    assertEquals(Instant.parse("2026-12-01T00:00:00Z"), dao.lastFilter.toExclusive());
  }

  @Test
  void execute_noFilters_saysNotFiltered() {
    logIn();

    interactor.execute(new TradeHistoryInputData(" ", null, null));

    assertFalse(presenter.success.filtered());
  }

  @Test
  void execute_anyFilter_saysFiltered() {
    logIn();

    interactor.execute(new TradeHistoryInputData(null, null, LocalDate.of(2026, 11, 30)));

    assertTrue(presenter.success.filtered());
  }

  @Test
  void execute_fromAfterTo_presentsErrorAndSkipsDataAccess() {
    logIn();

    interactor.execute(new TradeHistoryInputData(
        null, LocalDate.of(2026, 11, 30), LocalDate.of(2026, 11, 1)));

    assertEquals(TradeHistoryInteractor.START_AFTER_END, presenter.failure);
    assertNull(presenter.success);
    assertNull(dao.lastFilter);
  }

  @Test
  void execute_nobodyLoggedIn_presentsErrorAndSkipsDataAccess() {
    interactor.execute(everything());

    assertEquals(TradeHistoryInteractor.NOT_LOGGED_IN, presenter.failure);
    assertNull(presenter.success);
    assertNull(dao.lastFilter);
  }

  @Test
  void execute_userWithoutAccount_presentsError() {
    logIn();
    dao.account = Optional.empty();

    interactor.execute(everything());

    assertEquals(TradeHistoryInteractor.NO_ACCOUNT, presenter.failure);
    assertNull(presenter.success);
    assertNull(dao.lastFilter);
  }

  @Test
  void execute_noTrades_presentsEmptySuccess() {
    logIn();

    interactor.execute(everything());

    assertNotNull(presenter.success);
    assertTrue(presenter.success.rows().isEmpty());
    assertNull(presenter.failure);
  }

  @Test
  void execute_userLogsOutWhileReading_presentsNothing() {
    logIn();
    dao.toReturn.add(trade("AAPL", Instant.parse("2026-11-01T10:00:00Z")));
    dao.whileReading = session::clear;

    interactor.execute(everything());

    assertNull(presenter.success);
    assertNull(presenter.failure);
  }

  @Test
  void execute_otherUserLogsInWhileReading_presentsNothing() {
    logIn();
    dao.toReturn.add(trade("AAPL", Instant.parse("2026-11-01T10:00:00Z")));
    dao.whileReading = () -> session.start(new User("u-2", "bob", "hash"));

    interactor.execute(everything());

    assertNull(presenter.success);
    assertNull(presenter.failure);
  }

  private void logIn() {
    session.start(new User("u-1", "alice", "hash"));
  }

  private static TradeHistoryInputData everything() {
    return new TradeHistoryInputData(null, null, null);
  }

  private static Money price() {
    return Money.ofCents(23_140);
  }

  private static Trade trade(String ticker, Instant at) {
    return new Trade(ticker, 10, price(), at, "acc-1", "t-" + ticker);
  }
}
