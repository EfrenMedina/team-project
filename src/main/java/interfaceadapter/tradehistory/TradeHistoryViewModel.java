package interfaceadapter.tradehistory;

import interfaceadapter.ClearedOnLogout;
import interfaceadapter.ViewModel;
import interfaceadapter.ViewNames;
import java.util.Objects;

/**
 * Holds the Trade history screen's state. The presenter sets it, and the screen redraws
 * whenever it changes.
 *
 * <p>Logging out sends a separate {@value #CLEARED_PROPERTY} event, so the screen can empty
 * its filter boxes then. It can't tell from the state alone: a search with no results looks
 * the same as {@link TradeHistoryState#EMPTY}, and that must keep the filters.
 */
public class TradeHistoryViewModel extends ViewModel<TradeHistoryState>
    implements ClearedOnLogout {

  /** The screen this view model belongs to. */
  public static final String VIEW_NAME = ViewNames.TRADE_HISTORY;

  /** The property name sent to listeners when the state changes. */
  public static final String STATE_PROPERTY = "state";

  /** The property name sent to listeners when the user logs out. */
  public static final String CLEARED_PROPERTY = "cleared";

  /** Creates the view model with no trades. */
  public TradeHistoryViewModel() {
    super(VIEW_NAME);
    super.setState(TradeHistoryState.EMPTY);
  }

  /**
   * Replaces the state and tells the screen to redraw.
   *
   * @param newState what the screen should show
   * @throws NullPointerException if {@code newState} is null
   */
  @Override
  public void setState(TradeHistoryState newState) {
    super.setState(Objects.requireNonNull(newState, "newState"));
    firePropertyChanged(STATE_PROPERTY);
  }

  /** Forgets the user's trades and tells the screen to empty its filters. */
  @Override
  public void clearUserData() {
    setState(TradeHistoryState.EMPTY);
    firePropertyChanged(CLEARED_PROPERTY);
  }
}
