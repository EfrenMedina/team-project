package interfaceadapter.portfolio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import interfaceadapter.ViewNames;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Tests for {@link PortfolioViewModel}. */
class PortfolioViewModelTest {

  private final PortfolioViewModel viewModel = new PortfolioViewModel();

  @Test
  void new_startsEmptyOnThePortfolioScreen() {
    assertSame(PortfolioState.EMPTY, viewModel.getState());
    assertEquals(ViewNames.PORTFOLIO, viewModel.getViewName());
  }

  @Test
  void setState_tellsListeners() {
    List<String> events = new ArrayList<>();
    viewModel.addPropertyChangeListener(e -> events.add(e.getPropertyName()));
    PortfolioState errored = PortfolioState.EMPTY.withError("x");

    viewModel.setState(errored);

    assertSame(errored, viewModel.getState());
    assertEquals(List.of(PortfolioViewModel.STATE_PROPERTY), events);
  }

  @Test
  void setState_null_throws() {
    assertThrows(NullPointerException.class, () -> viewModel.setState(null));
  }

  @Test
  void clearUserData_resetsAndTellsListeners() {
    viewModel.setState(PortfolioState.EMPTY.withError("x"));
    List<String> events = new ArrayList<>();
    viewModel.addPropertyChangeListener(e -> events.add(e.getPropertyName()));

    viewModel.clearUserData();

    assertSame(PortfolioState.EMPTY, viewModel.getState());
    assertEquals(List.of(PortfolioViewModel.STATE_PROPERTY), events);
  }
}
