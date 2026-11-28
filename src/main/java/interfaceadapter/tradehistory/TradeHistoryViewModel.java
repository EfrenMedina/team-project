package interfaceadapter.tradehistory;

import interfaceadapter.ClearedOnLogout;
import interfaceadapter.ViewModel;
import interfaceadapter.ViewNames;
import java.util.Objects;

/**
 * Holds the Trade history screen's {@link TradeHistoryState} and tells the screen when it
 * changes. Every {@link #setState} notifies the listeners.
 */
public class TradeHistoryViewModel extends ViewModel<TradeHistoryState>
    implements ClearedOnLogout {

  /** The name of the screen, used to switch to it. */
  public static final String VIEW_NAME = ViewNames.TRADE_HISTORY;

  /** The name of the property change event fired whenever the state changes. */
  public static final String STATE_PROPERTY = "state";

  /** Creates the view model with no trades. */
  public TradeHistoryViewModel() {
    super(VIEW_NAME);
    super.setState(TradeHistoryState.EMPTY);
  }

  /**
   * Replaces the state and notifies every listener with a {@value #STATE_PROPERTY} event.
   *
   * @param newState what the screen should show
   * @throws NullPointerException if {@code newState} is null
   */
  @Override
  public void setState(TradeHistoryState newState) {
    super.setState(Objects.requireNonNull(newState, "newState"));
    firePropertyChanged(STATE_PROPERTY);
  }

  /** Forgets the logged-in user's trades. */
  @Override
  public void clearUserData() {
    setState(TradeHistoryState.EMPTY);
  }
}
