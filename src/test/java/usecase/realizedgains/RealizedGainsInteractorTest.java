package usecase.realizedgains;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dataaccess.InMemorySessionHolder;
import entity.Account;
import entity.CommissionPolicy;
import entity.FlatFeeCommission;
import entity.JournalEntry;
import entity.JournalEntryFactory;
import entity.Money;
import entity.OrderSide;
import entity.Trade;
import entity.User;
import entity.ZeroCommission;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import usecase.tradehistory.TradeHistoryFilter;

/** Tests for {@link RealizedGainsInteractor}. */
class RealizedGainsInteractorTest {

  /** Holds one account with its trades and journal entries. */
  private static final class FakeDao implements RealizedGainsDataAccessInterface {
    private Optional<Account> account = Optional.of(new Account("acc-1", "u-1"));
    private final List<Trade> trades = new ArrayList<>();
    private final List<JournalEntry> entries = new ArrayList<>();
    private Runnable whileReading = () -> { };

    @Override
    public Optional<Account> findAccountByUserId(String userId) {
      return "u-1".equals(userId) ? account : Optional.empty();
    }

    @Override
    public List<Trade> findTrades(TradeHistoryFilter filter) {
      whileReading.run();
      return "acc-1".equals(filter.accountId()) ? trades : List.of();
    }

    @Override
    public List<JournalEntry> findJournalEntries(String accountId) {
      return "acc-1".equals(accountId) ? entries : List.of();
    }
  }

  /** Records what the interactor sent. */
  private static final class RecordingPresenter implements RealizedGainsOutputBoundary {
    private RealizedGainsOutputData success;
    private String failure;

    @Override
    public void prepareSuccessView(RealizedGainsOutputData outputData) {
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
  private final RealizedGainsInteractor interactor =
      new RealizedGainsInteractor(dao, presenter, session);
  private int nextId;

  // ---- Done when: the wireframe's four sales ----

  @Test
  void execute_wireframeSales_showsEachSaleNewestFirstWithTotals() {
    session.start(alice());
    wireframeSales();

    interactor.execute(RealizedGainsInputData.ALL_TIME);

    RealizedGainsOutputData out = presenter.success;
    assertNull(out.year());
    assertEquals(4, out.sales().size());
    RealizedGainsOutputData.Sale tsla = out.sales().get(0);
    assertEquals("TSLA", tsla.ticker());
    assertEquals(2, tsla.quantity());
    assertEquals(Money.of("510.20"), tsla.proceeds());
    assertEquals(Money.of("537.80"), tsla.costBasis());
    assertEquals(Money.of("-27.60"), tsla.gain());
    assertEquals(new BigDecimal("-5.13"), tsla.returnPercent());
    assertEquals(List.of("TSLA", "MSFT", "AMZN", "GOOGL"),
        out.sales().stream().map(RealizedGainsOutputData.Sale::ticker).toList());

    assertEquals(Money.of("3340.95"), out.totalProceeds());
    assertEquals(Money.of("3250.00"), out.totalCostBasis());
    assertEquals(Money.of("90.95"), out.netGain());
    assertEquals(new BigDecimal("2.80"), out.returnPercent());
    assertEquals(Money.of("118.55"), out.gains());
    assertEquals(3, out.gainCount());
    assertEquals(Money.of("-27.60"), out.losses());
    assertEquals(1, out.lossCount());
    assertEquals(List.of(2026), out.years());
  }

  @Test
  void execute_wireframeSales_ordersSymbolsByLargestGain() {
    session.start(alice());
    wireframeSales();

    interactor.execute(RealizedGainsInputData.ALL_TIME);

    assertEquals(List.of(
        new RealizedGainsOutputData.SymbolGain("AMZN", Money.of("62.30")),
        new RealizedGainsOutputData.SymbolGain("GOOGL", Money.of("31.80")),
        new RealizedGainsOutputData.SymbolGain("MSFT", Money.of("24.45")),
        new RealizedGainsOutputData.SymbolGain("TSLA", Money.of("-27.60"))),
        presenter.success.bySymbol());
  }

  @Test
  void execute_twoSalesOfOneTicker_addsThemInTheChart() {
    session.start(alice());
    sell("AAPL", 1, "110.00", "100.00", "2026-03-01T15:00:00Z");
    sell("AAPL", 1, "95.00", "100.00", "2026-04-01T15:00:00Z");

    interactor.execute(RealizedGainsInputData.ALL_TIME);

    assertEquals(List.of(new RealizedGainsOutputData.SymbolGain("AAPL", Money.of("5.00"))),
        presenter.success.bySymbol());
  }

  @Test
  void execute_saleFee_isTakenOffTheGain() {
    session.start(alice());
    Trade trade = sellTrade("AAPL", 5, "170.00", "2026-06-01T15:00:00Z");
    dao.trades.add(trade);
    dao.entries.add(JournalEntryFactory.forSell(
        "e-fee", trade.soldAt(), trade, Money.of("750.00"), Money.of("9.99")));

    interactor.execute(RealizedGainsInputData.ALL_TIME);

    RealizedGainsOutputData.Sale sale = presenter.success.sales().get(0);
    assertEquals(Money.of("850.00"), sale.proceeds());
    assertEquals(Money.of("9.99"), sale.fees());
    assertEquals(Money.of("90.01"), sale.gain());
  }

  // ---- Commissions, as the commission policy charged them ----

  @Test
  void execute_buyAndSellAtTheSamePrice_showsLossOfBothCommissions() {
    session.start(alice());
    CommissionPolicy policy = new FlatFeeCommission();
    buy("AAPL", 1, "100.00", "2026-06-01T15:00:00Z", policy);
    sell("AAPL", 1, "100.00", "100.00", "2026-06-02T15:00:00Z", policy);

    interactor.execute(RealizedGainsInputData.ALL_TIME);

    RealizedGainsOutputData out = presenter.success;
    Money twoFees = FlatFeeCommission.DEFAULT_FEE.add(FlatFeeCommission.DEFAULT_FEE);
    assertEquals(Money.of("9.90"), twoFees);
    assertEquals(twoFees, out.sales().get(0).fees());
    assertEquals(Money.of("-9.90"), out.sales().get(0).gain());
    assertEquals(new BigDecimal("-9.90"), out.sales().get(0).returnPercent());
    assertEquals(Money.of("-9.90"), out.netGain());
    assertEquals(Money.of("9.90"), out.totalFees());
    assertEquals(1, out.lossCount());
    assertEquals(Money.of("-9.90"), out.losses());
  }

  @Test
  void execute_partSold_takesTheSameShareOfTheBuyCommission() {
    session.start(alice());
    CommissionPolicy policy = new FlatFeeCommission(Money.of("5.00"));
    buy("AAPL", 10, "100.00", "2026-06-01T15:00:00Z", policy);
    sell("AAPL", 4, "100.00", "400.00", "2026-06-02T15:00:00Z", policy);
    sell("AAPL", 6, "100.00", "600.00", "2026-06-03T15:00:00Z", policy);

    interactor.execute(RealizedGainsInputData.ALL_TIME);

    // Newest first: the last 6 shares carry the rest of the buy fee, $3.00
    List<RealizedGainsOutputData.Sale> sales = presenter.success.sales();
    assertEquals(Money.of("8.00"), sales.get(0).fees());
    assertEquals(Money.of("7.00"), sales.get(1).fees());
    assertEquals(Money.of("-15.00"), presenter.success.netGain());
  }

  @Test
  void execute_feeChangedBetweenTrades_usesWhatEachTradeWasCharged() {
    session.start(alice());
    buy("AAPL", 1, "100.00", "2026-06-01T15:00:00Z", new ZeroCommission());
    sell("AAPL", 1, "110.00", "100.00", "2026-06-02T15:00:00Z", new FlatFeeCommission());

    interactor.execute(RealizedGainsInputData.ALL_TIME);

    assertEquals(Money.of("4.95"), presenter.success.sales().get(0).fees());
    assertEquals(Money.of("5.05"), presenter.success.sales().get(0).gain());
  }

  @Test
  void execute_buyFeesOfOtherTickers_areNotTaken() {
    session.start(alice());
    CommissionPolicy policy = new FlatFeeCommission();
    buy("MSFT", 1, "100.00", "2026-06-01T15:00:00Z", policy);
    buy("AAPL", 1, "100.00", "2026-06-01T16:00:00Z", policy);
    sell("AAPL", 1, "100.00", "100.00", "2026-06-02T15:00:00Z", policy);

    interactor.execute(RealizedGainsInputData.ALL_TIME);

    assertEquals(Money.of("9.90"), presenter.success.sales().get(0).fees());
  }

  // ---- Year ----

  @Test
  void execute_year_showsOnlyThatYearAndListsEveryYear() {
    session.start(alice());
    sell("AAPL", 1, "110.00", "100.00", "2025-12-31T23:59:59Z");
    sell("MSFT", 2, "90.00", "100.00", "2026-01-01T00:00:00Z");
    sell("AAPL", 1, "130.00", "100.00", "2024-05-01T15:00:00Z");

    interactor.execute(new RealizedGainsInputData(2025));

    RealizedGainsOutputData out = presenter.success;
    assertEquals(2025, out.year());
    assertEquals(1, out.sales().size());
    assertEquals(Money.of("10.00"), out.netGain());
    assertEquals(List.of(2026, 2025, 2024), out.years());
  }

  @Test
  void execute_yearWithNoSales_showsNothingButKeepsTheYears() {
    session.start(alice());
    sell("AAPL", 1, "110.00", "100.00", "2026-02-01T15:00:00Z");

    interactor.execute(new RealizedGainsInputData(2020));

    RealizedGainsOutputData out = presenter.success;
    assertTrue(out.sales().isEmpty());
    assertTrue(out.bySymbol().isEmpty());
    assertEquals(Money.ZERO, out.netGain());
    assertEquals(new BigDecimal("0.00"), out.returnPercent());
    assertEquals(List.of(2026), out.years());
  }

  // ---- What isn't a sale ----

  @Test
  void execute_noSales_showsAnEmptyReport() {
    session.start(alice());
    Trade buy = new Trade("AAPL", OrderSide.BUY, 5, Money.of("100.00"),
        Instant.parse("2026-02-01T15:00:00Z"), "acc-1", "t-buy");
    dao.trades.add(buy);
    dao.entries.add(JournalEntryFactory.forBuy("e-buy", buy.soldAt(), buy, Money.ZERO));

    interactor.execute(RealizedGainsInputData.ALL_TIME);

    assertTrue(presenter.success.sales().isEmpty());
    assertEquals(0, presenter.success.gainCount());
    assertTrue(presenter.success.years().isEmpty());
  }

  @Test
  void execute_saleAtCost_isCountedAsNeitherGainNorLoss() {
    session.start(alice());
    sell("AAPL", 1, "100.00", "100.00", "2026-02-01T15:00:00Z");

    interactor.execute(RealizedGainsInputData.ALL_TIME);

    assertEquals(1, presenter.success.sales().size());
    assertEquals(0, presenter.success.gainCount());
    assertEquals(0, presenter.success.lossCount());
  }

  @Test
  void execute_buys_areLeftOut() {
    session.start(alice());
    dao.trades.add(new Trade("AAPL", OrderSide.BUY, 1, Money.of("100.00"),
        Instant.parse("2026-01-02T15:00:00Z"), "acc-1", "buy-1"));
    sell("AAPL", 1, "110.00", "100.00", "2026-02-01T15:00:00Z");

    interactor.execute(RealizedGainsInputData.ALL_TIME);

    assertEquals(1, presenter.success.sales().size());
  }

  @Test
  void execute_saleWithNoTime_isLeftOut() {
    session.start(alice());
    dao.trades.add(new Trade("AAPL", OrderSide.SELL, 1, Money.of("110.00"), null, "acc-1",
        "sale-without-time"));

    interactor.execute(RealizedGainsInputData.ALL_TIME);

    assertTrue(presenter.success.sales().isEmpty());
  }

  @Test
  void execute_saleWithoutItsEntry_isLeftOut() {
    session.start(alice());
    dao.trades.add(sellTrade("AAPL", 1, "110.00", "2026-02-01T15:00:00Z"));

    interactor.execute(RealizedGainsInputData.ALL_TIME);

    assertTrue(presenter.success.sales().isEmpty());
  }

  @Test
  void execute_twoSameSalesAtTheSameTime_eachGetsItsOwnEntry() {
    session.start(alice());
    sell("AAPL", 1, "110.00", "100.00", "2026-02-01T15:00:00Z");
    sell("AAPL", 1, "120.00", "100.00", "2026-02-01T15:00:00Z");

    interactor.execute(RealizedGainsInputData.ALL_TIME);

    assertEquals(2, presenter.success.sales().size());
    assertEquals(Money.of("30.00"), presenter.success.netGain());
  }

  // ---- Failures ----

  @Test
  void execute_notLoggedIn_fails() {
    interactor.execute(RealizedGainsInputData.ALL_TIME);

    assertEquals(RealizedGainsInteractor.NOT_LOGGED_IN, presenter.failure);
    assertNull(presenter.success);
  }

  @Test
  void execute_noAccount_fails() {
    session.start(alice());
    dao.account = Optional.empty();

    interactor.execute(RealizedGainsInputData.ALL_TIME);

    assertEquals(RealizedGainsInteractor.NO_ACCOUNT, presenter.failure);
  }

  @Test
  void execute_loggedOutWhileReading_showsNothing() {
    session.start(alice());
    sell("AAPL", 1, "110.00", "100.00", "2026-02-01T15:00:00Z");
    dao.whileReading = session::clear;

    interactor.execute(RealizedGainsInputData.ALL_TIME);

    assertNull(presenter.success);
    assertNull(presenter.failure);
  }

  @Test
  void execute_nullInput_throws() {
    assertThrows(NullPointerException.class, () -> interactor.execute(null));
  }

  @Test
  void constructor_nullArgument_throws() {
    assertThrows(NullPointerException.class,
        () -> new RealizedGainsInteractor(null, presenter, session));
  }

  @Test
  void percentOf_zeroWhole_isZero() {
    assertEquals(new BigDecimal("0.00"),
        RealizedGainsInteractor.percentOf(Money.of("5.00"), Money.ZERO));
  }

  // ---- Helpers ----

  /** The four sales of wireframe 10, saved oldest first like the data stores return them. */
  private void wireframeSales() {
    sell("GOOGL", 4, "162.45", "618.00", "2026-09-11T15:00:00Z");
    sell("AMZN", 5, "184.10", "858.20", "2026-09-18T15:00:00Z");
    sell("MSFT", 3, "420.15", "1236.00", "2026-10-20T15:00:00Z");
    sell("TSLA", 2, "255.10", "537.80", "2026-10-24T15:00:00Z");
  }

  /** Saves a purchase and its journal entry, charged by a commission policy. */
  private void buy(
      String ticker, long quantity, String price, String when, CommissionPolicy policy) {
    Trade trade = new Trade(ticker, OrderSide.BUY, quantity, Money.of(price),
        Instant.parse(when), "acc-1", "t-" + (++nextId));
    dao.trades.add(trade);
    dao.entries.add(JournalEntryFactory.forBuy("e-" + (++nextId), trade.soldAt(), trade,
        policy.commissionFor(quantity, trade.pricePerShare())));
  }

  /** Saves a sale and its journal entry, charged by a commission policy. */
  private void sell(String ticker, long quantity, String price, String cost, String when,
      CommissionPolicy policy) {
    Trade trade = sellTrade(ticker, quantity, price, when);
    dao.trades.add(trade);
    dao.entries.add(JournalEntryFactory.forSell("e-" + (++nextId), trade.soldAt(), trade,
        Money.of(cost), policy.commissionFor(quantity, trade.pricePerShare())));
  }

  /** Saves a sale and its journal entry, as the sell use case does. */
  private void sell(String ticker, long quantity, String price, String cost, String when) {
    Trade trade = sellTrade(ticker, quantity, price, when);
    dao.trades.add(trade);
    dao.entries.add(JournalEntryFactory.forSell(
        "e-" + (++nextId), trade.soldAt(), trade, Money.of(cost), Money.ZERO));
  }

  private Trade sellTrade(String ticker, long quantity, String price, String when) {
    return new Trade(ticker, OrderSide.SELL, quantity, Money.of(price), Instant.parse(when),
        "acc-1", "t-" + (++nextId));
  }

  private static User alice() {
    return new User("u-1", "alice", "hash");
  }
}
