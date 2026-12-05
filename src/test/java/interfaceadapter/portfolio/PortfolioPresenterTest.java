package interfaceadapter.portfolio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import entity.Money;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import usecase.portfolio.PortfolioOutputData;

/** Tests for {@link PortfolioPresenter}. */
class PortfolioPresenterTest {

  private final PortfolioViewModel viewModel = new PortfolioViewModel();
  private final PortfolioPresenter presenter = new PortfolioPresenter(viewModel);

  @Test
  void prepareSuccessView_putsCentsAndPercentagesInTheState() {
    presenter.prepareSuccessView(output(List.of()));

    PortfolioState state = viewModel.getState();
    assertTrue(state.loaded());
    PortfolioState.Row tsla = state.rows().get(0);
    assertEquals("TSLA", tsla.ticker());
    assertEquals(8L, tsla.quantity());
    assertEquals(26_890L, tsla.averageCostCents());
    assertEquals(25_130L, tsla.priceCents());
    assertEquals(201_040L, tsla.marketValueCents());
    assertEquals(-2_792L, tsla.todayCents());
    assertEquals(-14_080L, tsla.unrealizedCents());
    assertEquals(new BigDecimal("-6.55"), tsla.returnPercent());
    assertEquals(94_175L, state.cashCents());
    assertEquals(201_040L, state.stocksCents());
    assertEquals(-14_080L, state.unrealizedCents());
    assertEquals(295_215L, state.totalValueCents());
    assertEquals(-4_785L, state.allTimeCents());
    assertEquals(9_095L, state.realizedCents());
    assertNull(state.error());
    assertNull(state.notice());
  }

  @Test
  void prepareSuccessView_unpricedHolding_keepsNullsAndAddsNotice() {
    PortfolioOutputData.Holding unpriced = new PortfolioOutputData.Holding(
        "MSFT", 1, Money.of("300.00"), Money.of("300.00"), null, Money.of("300.00"),
        null, null, null);
    presenter.prepareSuccessView(new PortfolioOutputData(
        List.of(unpriced), Money.ZERO, Money.of("300.00"), Money.of("300.00"), Money.ZERO,
        BigDecimal.ZERO, Money.ZERO, BigDecimal.ZERO, Money.of("300.00"), Money.ZERO,
        BigDecimal.ZERO, Money.ZERO, List.of("MSFT")));

    PortfolioState.Row row = viewModel.getState().rows().get(0);
    assertNull(row.priceCents());
    assertNull(row.todayCents());
    assertNull(row.unrealizedCents());
    assertNull(row.returnPercent());
    assertEquals(30_000L, row.marketValueCents());
    assertEquals("Prices for MSFT couldn't be loaded, so they are counted at what you paid.",
        viewModel.getState().notice());
  }

  @Test
  void prepareFailView_keepsWhatWasShownAndAddsTheError() {
    presenter.prepareSuccessView(output(List.of()));
    PortfolioState before = viewModel.getState();

    presenter.prepareFailView("Nope");

    PortfolioState after = viewModel.getState();
    assertEquals("Nope", after.error());
    assertEquals(before.rows(), after.rows());
    assertEquals(before.totalValueCents(), after.totalValueCents());
  }

  @Test
  void prepareSuccessView_afterAnError_clearsIt() {
    presenter.prepareFailView("Nope");

    presenter.prepareSuccessView(output(List.of()));

    assertNull(viewModel.getState().error());
  }

  @Test
  void notice_severalTickers_namesThemAll() {
    assertEquals("Prices for AAPL, MSFT couldn't be loaded, so they are counted at what you "
        + "paid.", PortfolioPresenter.notice(List.of("AAPL", "MSFT")));
    assertNull(PortfolioPresenter.notice(List.of()));
  }

  @Test
  void constructor_nullViewModel_throws() {
    assertThrows(NullPointerException.class, () -> new PortfolioPresenter(null));
  }

  @Test
  void clearUserData_goesBackToEmpty() {
    presenter.prepareSuccessView(output(List.of()));

    viewModel.clearUserData();

    assertSame(PortfolioState.EMPTY, viewModel.getState());
  }

  private static PortfolioOutputData output(List<String> unpriced) {
    PortfolioOutputData.Holding tsla = new PortfolioOutputData.Holding(
        "TSLA", 8, Money.of("268.90"), Money.of("2151.20"), Money.of("251.30"),
        Money.of("2010.40"), Money.of("-27.92"), Money.of("-140.80"), new BigDecimal("-6.55"));
    return new PortfolioOutputData(
        List.of(tsla), Money.of("941.75"), Money.of("2010.40"), Money.of("2151.20"),
        Money.of("-140.80"), new BigDecimal("-6.55"), Money.of("-27.92"),
        new BigDecimal("-0.94"), Money.of("2952.15"), Money.of("-47.85"),
        new BigDecimal("-1.60"), Money.of("90.95"), unpriced);
  }
}
