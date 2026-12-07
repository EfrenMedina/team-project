package usecase.watchlist;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dataaccess.InMemorySessionHolder;
import dataaccess.InMemoryUserDataAccessObject;
import entity.CompanyProfile;
import entity.Money;
import entity.PricePoint;
import entity.Quote;
import entity.Stock;
import entity.User;
import entity.Watchlist;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import usecase.shared.StockDataGateway;
import usecase.shared.StockDataUnavailableException;

/** Tests for the add, remove and list watchlist interactors. */
class WatchlistInteractorsTest {

  private static final String USER_ID = "user-1";

  private final InMemoryUserDataAccessObject dataAccess = new InMemoryUserDataAccessObject();
  private final InMemorySessionHolder session = new InMemorySessionHolder();
  private final RecordingPresenter presenter = new RecordingPresenter();
  private final StubStockData stockData = new StubStockData();

  private final AddToWatchlistInteractor add =
      new AddToWatchlistInteractor(dataAccess, presenter, stockData, session);
  private final RemoveFromWatchlistInteractor remove =
      new RemoveFromWatchlistInteractor(dataAccess, presenter, stockData, session);
  private final ListWatchlistInteractor list =
      new ListWatchlistInteractor(dataAccess, presenter, stockData, session);

  @BeforeEach
  void logIn() {
    session.start(new User(USER_ID, "alice", "hash"));
  }

  // ---- Add ----

  @Test
  void add_newStock_savesItAndReportsTheListWithPrices() {
    stockData.prices.put("AAPL", "190.00");

    add.execute(new WatchlistInputData(" aapl "));

    assertEquals(List.of("AAPL"), saved());
    assertEquals("Added AAPL to your watchlist", presenter.success.message());
    WatchlistItem item = presenter.success.items().get(0);
    assertEquals("AAPL", item.ticker());
    assertEquals(Money.of("190.00"), item.price());
    assertEquals(Money.of("10.00"), item.change());
    assertEquals(new BigDecimal("5.56"), item.changePercent());
  }

  @Test
  void add_duplicate_isRefusedAndNothingChanges() {
    add.execute(new WatchlistInputData("AAPL"));

    add.execute(new WatchlistInputData("aapl"));

    assertEquals("AAPL is already on your watchlist", presenter.error);
    assertEquals(List.of("AAPL"), saved());
  }

  @Test
  void add_fiftyFirstStock_isRefused() {
    for (int i = 1; i <= Watchlist.MAX_SIZE; i++) {
      add.execute(new WatchlistInputData("T" + i));
    }
    assertEquals(Watchlist.MAX_SIZE, saved().size());
    assertNull(presenter.error);

    add.execute(new WatchlistInputData("T51"));

    assertEquals(AddToWatchlistInteractor.FULL, presenter.error);
    assertEquals(Watchlist.MAX_SIZE, saved().size());
    assertFalse(saved().contains("T51"));
  }

  @Test
  void add_blankTicker_isRefused() {
    add.execute(new WatchlistInputData("  "));

    assertEquals(AddToWatchlistInteractor.MISSING_TICKER, presenter.error);
    assertEquals(List.of(), saved());
  }

  @Test
  void add_notLoggedIn_isRefused() {
    session.clear();

    add.execute(new WatchlistInputData("AAPL"));

    assertEquals(AddToWatchlistInteractor.NOT_LOGGED_IN, presenter.error);
  }

  @Test
  void add_priceUnavailable_stillAddsTheStockWithoutPrice() {
    stockData.down.add("AAPL");

    add.execute(new WatchlistInputData("AAPL"));

    assertEquals(List.of("AAPL"), saved());
    assertFalse(presenter.success.items().get(0).hasPrice());
  }

  @Test
  void add_twoUsers_keepSeparateLists() {
    add.execute(new WatchlistInputData("AAPL"));
    session.start(new User("user-2", "bob", "hash"));

    add.execute(new WatchlistInputData("MSFT"));

    assertEquals(List.of("AAPL"), saved());
    assertEquals(List.of("MSFT"), dataAccess.findWatchlist("user-2").tickers());
  }

  // ---- Remove ----

  @Test
  void remove_onList_removesItAndReportsTheRest() {
    add.execute(new WatchlistInputData("AAPL"));
    add.execute(new WatchlistInputData("MSFT"));

    remove.execute(new WatchlistInputData("aapl"));

    assertEquals(List.of("MSFT"), saved());
    assertEquals("Removed AAPL from your watchlist", presenter.success.message());
    assertEquals(List.of("MSFT"), tickers(presenter.success));
  }

  @Test
  void remove_notOnList_isRefused() {
    remove.execute(new WatchlistInputData("AAPL"));

    assertEquals("AAPL isn't on your watchlist", presenter.error);
  }

  @Test
  void remove_thenAddAgain_works() {
    add.execute(new WatchlistInputData("AAPL"));
    remove.execute(new WatchlistInputData("AAPL"));

    add.execute(new WatchlistInputData("AAPL"));

    assertEquals(List.of("AAPL"), saved());
  }

  @Test
  void remove_notLoggedIn_fails() {
    session.clear();

    remove.execute(new WatchlistInputData("AAPL"));

    assertEquals(RemoveFromWatchlistInteractor.NOT_LOGGED_IN, presenter.error);
  }

  // ---- List ----

  @Test
  void list_reportsTheStocksInTheOrderAdded() {
    add.execute(new WatchlistInputData("MSFT"));
    add.execute(new WatchlistInputData("AAPL"));

    list.execute();

    assertEquals(List.of("MSFT", "AAPL"), tickers(presenter.success));
    assertNull(presenter.success.message());
  }

  @Test
  void list_eachCall_getsTheLatestPrices() {
    add.execute(new WatchlistInputData("AAPL"));
    stockData.prices.put("AAPL", "190.00");
    list.execute();
    assertEquals(Money.of("190.00"), presenter.success.items().get(0).price());

    // The next refresh sees the new price
    stockData.prices.put("AAPL", "195.50");
    list.execute();

    assertEquals(Money.of("195.50"), presenter.success.items().get(0).price());
  }

  @Test
  void list_empty_reportsNoItems() {
    list.execute();

    assertEquals(List.of(), presenter.success.items());
  }

  @Test
  void list_notLoggedIn_isRefused() {
    session.clear();

    list.execute();

    assertEquals(ListWatchlistInteractor.NOT_LOGGED_IN, presenter.error);
    assertTrue(presenter.calls.stream().noneMatch("success"::equals));
  }

  // ---- Logging out while prices load ----

  @Test
  void add_loggedOutWhilePricesLoad_savesButPresentsNothing() {
    stockData.whileFetching = session::clear;

    add.execute(new WatchlistInputData("AAPL"));

    assertEquals(List.of("AAPL"), saved());
    assertEquals(List.of(), presenter.calls);
  }

  @Test
  void remove_otherUserLoggedInWhilePricesLoad_presentsNothing() {
    add.execute(new WatchlistInputData("AAPL"));
    add.execute(new WatchlistInputData("MSFT"));
    presenter.calls.clear();
    stockData.whileFetching = () -> session.start(new User("user-2", "bob", "hash"));

    remove.execute(new WatchlistInputData("AAPL"));

    assertEquals(List.of("MSFT"), saved());
    assertEquals(List.of(), presenter.calls);
  }

  @Test
  void list_otherUserLoggedInWhilePricesLoad_presentsNothing() {
    add.execute(new WatchlistInputData("AAPL"));
    presenter.calls.clear();
    stockData.whileFetching = () -> session.start(new User("user-2", "bob", "hash"));

    list.execute();

    assertEquals(List.of(), presenter.calls);
  }

  // ---- Helpers ----

  private List<String> saved() {
    return dataAccess.findWatchlist(USER_ID).tickers();
  }

  private static List<String> tickers(WatchlistOutputData output) {
    return output.items().stream().map(WatchlistItem::ticker).toList();
  }

  /** Records the last outcome. */
  private static final class RecordingPresenter implements WatchlistOutputBoundary {
    private final List<String> calls = new ArrayList<>();
    private WatchlistOutputData success;
    private String error;

    @Override
    public void prepareSuccessView(WatchlistOutputData outputData) {
      calls.add("success");
      success = outputData;
      error = null;
    }

    @Override
    public void prepareFailView(String message) {
      calls.add("fail");
      error = message;
    }
  }

  /** Quotes each stock at its set price ($100.00 if none) with a previous close $10 lower. */
  private static final class StubStockData implements StockDataGateway {
    private final Map<String, String> prices = new HashMap<>();
    private final Set<String> down = new HashSet<>();
    /** Runs during each quote request, to change the session while prices load. */
    private Runnable whileFetching = () -> { };

    @Override
    public Quote getQuote(String ticker) throws StockDataUnavailableException {
      whileFetching.run();
      if (down.contains(ticker)) {
        throw new StockDataUnavailableException("down");
      }
      Money price = Money.of(prices.getOrDefault(ticker, "100.00"));
      Money previous = price.subtract(Money.of("10.00"));
      return new Quote(ticker, price, price, price, price, previous,
          Instant.parse("2026-11-28T14:30:00Z"));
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
