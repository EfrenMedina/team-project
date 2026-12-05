package interfaceadapter.realizedgains;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import entity.Money;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import usecase.realizedgains.RealizedGainsOutputData;

/** Tests for {@link RealizedGainsPresenter}. */
class RealizedGainsPresenterTest {

  private final RealizedGainsViewModel viewModel = new RealizedGainsViewModel();
  private final RealizedGainsPresenter presenter = new RealizedGainsPresenter(viewModel);

  @Test
  void prepareSuccessView_turnsMoneyIntoCentsAndDatesIntoText() {
    presenter.prepareSuccessView(output(2026));

    RealizedGainsState state = viewModel.getState();
    assertTrue(state.loaded());
    assertEquals(2026, state.year());
    assertEquals(List.of(2026, 2025), state.years());
    assertEquals(new RealizedGainsState.Row(
        "Oct 24, 2026", "TSLA", 2, 51020, 53780, -2760, new BigDecimal("-5.13")),
        state.rows().get(0));
    assertEquals(List.of(new RealizedGainsState.Bar("TSLA", -2760)), state.bySymbol());
    assertEquals(51020, state.totalProceedsCents());
    assertEquals(53780, state.totalCostCents());
    assertEquals(-2760, state.netCents());
    assertEquals(0, state.gainsCents());
    assertEquals(0, state.gainCount());
    assertEquals(-2760, state.lossesCents());
    assertEquals(1, state.lossCount());
    assertEquals("You didn't sell any shares in 2026.", state.emptyMessage());
    assertNull(state.error());
  }

  @Test
  void prepareSuccessView_allTime_saysNoSalesYet() {
    presenter.prepareSuccessView(output(null));

    assertEquals(RealizedGainsState.NO_SALES, viewModel.getState().emptyMessage());
  }

  @Test
  void prepareFailView_keepsWhatIsShownAndAddsTheError() {
    presenter.prepareSuccessView(output(null));

    presenter.prepareFailView("Oops");

    assertEquals("Oops", viewModel.getState().error());
    assertEquals(1, viewModel.getState().rows().size());
  }

  @Test
  void prepareSuccessView_afterError_clearsIt() {
    presenter.prepareFailView("Oops");

    presenter.prepareSuccessView(output(null));

    assertNull(viewModel.getState().error());
  }

  @Test
  void constructor_nullViewModel_throws() {
    assertThrows(NullPointerException.class, () -> new RealizedGainsPresenter(null));
  }

  private static RealizedGainsOutputData output(Integer year) {
    Money loss = Money.of("-27.60");
    return new RealizedGainsOutputData(year,
        List.of(new RealizedGainsOutputData.Sale(Instant.parse("2026-10-24T23:30:00Z"), "TSLA", 2,
            Money.of("510.20"), Money.of("537.80"), loss, new BigDecimal("-5.13"))),
        List.of(new RealizedGainsOutputData.SymbolGain("TSLA", loss)),
        Money.of("510.20"), Money.of("537.80"), loss, new BigDecimal("-5.13"),
        Money.ZERO, 0, loss, 1, List.of(2026, 2025));
  }
}
