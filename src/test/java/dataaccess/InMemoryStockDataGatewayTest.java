package dataaccess;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import entity.CompanyProfile;
import entity.PricePoint;
import entity.Quote;
import entity.Stock;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import usecase.shared.StockDataGateway;
import usecase.shared.StockDataUnavailableException;

class InMemoryStockDataGatewayTest {

  private static final LocalDate FROM = FakeStockDataGateway.LAST_RECORDED_DAY.minusMonths(1);
  private static final LocalDate TO = FakeStockDataGateway.LAST_RECORDED_DAY;

  private CountingGateway source;
  private MutableClock clock;
  private InMemoryStockDataGateway cache;

  @BeforeEach
  void setUp() {
    source = new CountingGateway(new FakeStockDataGateway());
    clock = new MutableClock(Instant.parse("2026-11-30T12:00:00Z"));
    cache = new InMemoryStockDataGateway(source, clock);
  }

  // ---- Quotes: 60 seconds ----

  @Test
  void getQuote_askedTwiceWithinOneMinute_asksTheSourceOnce() throws Exception {
    Quote first = cache.getQuote("AAPL");
    clock.advance(Duration.ofSeconds(59));
    Quote second = cache.getQuote("AAPL");

    assertSame(first, second);
    assertEquals(1, source.quoteCalls);
  }

  @Test
  void getQuote_askedAgainAfterOneMinute_asksTheSourceAgain() throws Exception {
    cache.getQuote("AAPL");
    clock.advance(Duration.ofSeconds(60));
    cache.getQuote("AAPL");

    assertEquals(2, source.quoteCalls);
  }

  @Test
  void getQuote_differentTickers_areCachedSeparately() throws Exception {
    cache.getQuote("AAPL");
    cache.getQuote("MSFT");
    cache.getQuote("AAPL");

    assertEquals(2, source.quoteCalls);
  }

  // ---- Profiles and histories: 24 hours ----

  @Test
  void getProfile_keptForOneDay() throws Exception {
    cache.getProfile("AAPL");
    clock.advance(Duration.ofHours(24).minusSeconds(1));
    cache.getProfile("AAPL");
    assertEquals(1, source.profileCalls);

    clock.advance(Duration.ofSeconds(1));
    cache.getProfile("AAPL");
    assertEquals(2, source.profileCalls);
  }

  @Test
  void getDailyHistory_keptForOneDay() throws Exception {
    cache.getDailyHistory("AAPL", FROM, TO);
    clock.advance(Duration.ofHours(23));
    cache.getDailyHistory("AAPL", FROM, TO);
    assertEquals(1, source.historyCalls);

    clock.advance(Duration.ofHours(1));
    cache.getDailyHistory("AAPL", FROM, TO);
    assertEquals(2, source.historyCalls);
  }

  @Test
  void getDailyHistory_differentRanges_areCachedSeparately() throws Exception {
    List<PricePoint> month = cache.getDailyHistory("AAPL", FROM, TO);
    List<PricePoint> year = cache.getDailyHistory("AAPL", TO.minusYears(1), TO);

    assertEquals(2, source.historyCalls);
    assertEquals(source.inner.getDailyHistory("AAPL", FROM, TO), month);
    assertEquals(source.inner.getDailyHistory("AAPL", TO.minusYears(1), TO), year);
  }

  // ---- Searches and failures ----

  @Test
  void search_isNeverCached() throws Exception {
    cache.search("AAPL");
    cache.search("AAPL");

    assertEquals(2, source.searchCalls);
  }

  @Test
  void failure_isNotCached_soTheNextRequestTriesAgain() {
    assertThrows(StockDataUnavailableException.class, () -> cache.getQuote("NOPE"));
    assertThrows(StockDataUnavailableException.class, () -> cache.getQuote("NOPE"));

    assertEquals(2, source.quoteCalls);
  }

  @Test
  void constructor_nullArguments_throw() {
    assertThrows(NullPointerException.class, () -> new InMemoryStockDataGateway(null, clock));
    assertThrows(NullPointerException.class, () -> new InMemoryStockDataGateway(source, null));
  }

  // ---- Helpers ----

  /** Passes every call to another gateway and counts them. */
  private static final class CountingGateway implements StockDataGateway {
    final StockDataGateway inner;
    int searchCalls;
    int quoteCalls;
    int profileCalls;
    int historyCalls;

    CountingGateway(StockDataGateway inner) {
      this.inner = inner;
    }

    @Override
    public List<Stock> search(String query) throws StockDataUnavailableException {
      searchCalls++;
      return inner.search(query);
    }

    @Override
    public Quote getQuote(String ticker) throws StockDataUnavailableException {
      quoteCalls++;
      return inner.getQuote(ticker);
    }

    @Override
    public CompanyProfile getProfile(String ticker) throws StockDataUnavailableException {
      profileCalls++;
      return inner.getProfile(ticker);
    }

    @Override
    public List<PricePoint> getDailyHistory(String ticker, LocalDate from, LocalDate to)
        throws StockDataUnavailableException {
      historyCalls++;
      return inner.getDailyHistory(ticker, from, to);
    }
  }

  /** A clock that only moves when told to. */
  private static final class MutableClock extends Clock {
    private Instant now;

    MutableClock(Instant start) {
      this.now = start;
    }

    void advance(Duration duration) {
      now = now.plus(duration);
    }

    @Override
    public Instant instant() {
      return now;
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }
  }
}
