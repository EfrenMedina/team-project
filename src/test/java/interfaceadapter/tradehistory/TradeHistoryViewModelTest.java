package interfaceadapter.tradehistory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Tests for {@link TradeHistoryViewModel}. */
class TradeHistoryViewModelTest {
  private final TradeHistoryViewModel viewModel = new TradeHistoryViewModel();

  @Test
  void new_viewModel_startsEmpty() {
    assertEquals(TradeHistoryState.EMPTY, viewModel.getState());
    assertEquals("trade history", viewModel.getViewName());
  }

  @Test
  void setState_anyState_notifiesListeners() {
    List<Object> seen = new ArrayList<>();
    viewModel.addPropertyChangeListener(e -> seen.add(e.getNewValue()));
    TradeHistoryState state = new TradeHistoryState(List.of(), "oops");

    viewModel.setState(state);

    assertEquals(List.of(state), seen);
  }

  @Test
  void clearUserData_afterError_goesBackToEmpty() {
    viewModel.setState(new TradeHistoryState(List.of(), "oops"));

    viewModel.clearUserData();

    assertEquals(TradeHistoryState.EMPTY, viewModel.getState());
  }

  @Test
  void setState_null_throws() {
    assertThrows(NullPointerException.class, () -> viewModel.setState(null));
  }
}
