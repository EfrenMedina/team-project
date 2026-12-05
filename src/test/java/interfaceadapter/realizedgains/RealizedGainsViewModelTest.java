package interfaceadapter.realizedgains;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import interfaceadapter.ViewNames;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Tests for {@link RealizedGainsViewModel} and {@link RealizedGainsState}. */
class RealizedGainsViewModelTest {

  private final RealizedGainsViewModel viewModel = new RealizedGainsViewModel();

  @Test
  void newViewModel_isEmptyAndNamedForItsScreen() {
    assertSame(RealizedGainsState.EMPTY, viewModel.getState());
    assertFalse(viewModel.getState().loaded());
    assertEquals(ViewNames.REALIZED_GAINS, viewModel.getViewName());
  }

  @Test
  void setState_tellsListeners() {
    List<String> events = new ArrayList<>();
    viewModel.addPropertyChangeListener(e -> events.add(e.getPropertyName()));

    viewModel.setState(RealizedGainsState.EMPTY.withError("x"));

    assertEquals(List.of(RealizedGainsViewModel.STATE_PROPERTY), events);
    assertEquals("x", viewModel.getState().error());
  }

  @Test
  void clearUserData_goesBackToEmpty() {
    viewModel.setState(RealizedGainsState.EMPTY.withError("x"));

    viewModel.clearUserData();

    assertSame(RealizedGainsState.EMPTY, viewModel.getState());
  }

  @Test
  void setState_null_throws() {
    assertThrows(NullPointerException.class, () -> viewModel.setState(null));
  }
}
