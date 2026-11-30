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
  void newViewModel_startsEmpty() {
    assertEquals(TradeHistoryState.EMPTY, viewModel.getState());
    assertEquals("trade history", viewModel.getViewName());
  }

  @Test
  void setState_anyState_sendsOneStateEvent() {
    List<String> seen = new ArrayList<>();
    viewModel.addPropertyChangeListener(e -> seen.add(e.getPropertyName()));

    viewModel.setState(new TradeHistoryState(List.of(), "oops", TradeHistoryState.NO_TRADES));

    assertEquals(List.of(TradeHistoryViewModel.STATE_PROPERTY), seen);
  }

  @Test
  void setState_emptyResult_doesNotSendClearedEvent() {
    List<String> seen = new ArrayList<>();
    viewModel.addPropertyChangeListener(e -> seen.add(e.getPropertyName()));

    viewModel.setState(TradeHistoryState.EMPTY);

    assertEquals(List.of(TradeHistoryViewModel.STATE_PROPERTY), seen);
  }

  @Test
  void clearUserData_afterError_goesBackToEmptyAndSendsClearedEvent() {
    viewModel.setState(new TradeHistoryState(List.of(), "oops", TradeHistoryState.NO_MATCHES));
    List<String> seen = new ArrayList<>();
    viewModel.addPropertyChangeListener(e -> seen.add(e.getPropertyName()));

    viewModel.clearUserData();

    assertEquals(TradeHistoryState.EMPTY, viewModel.getState());
    assertEquals(
        List.of(TradeHistoryViewModel.STATE_PROPERTY, TradeHistoryViewModel.CLEARED_PROPERTY),
        seen);
  }

  @Test
  void setState_null_throws() {
    assertThrows(NullPointerException.class, () -> viewModel.setState(null));
  }
}
