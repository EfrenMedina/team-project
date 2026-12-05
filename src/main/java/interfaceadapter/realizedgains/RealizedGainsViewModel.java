package interfaceadapter.realizedgains;

import interfaceadapter.ClearedOnLogout;
import interfaceadapter.ViewModel;
import interfaceadapter.ViewNames;
import java.util.Objects;

/**
 * Holds the Realized gains screen's state. The presenter sets it, and the screen redraws
 * whenever it changes.
 */
public class RealizedGainsViewModel extends ViewModel<RealizedGainsState>
    implements ClearedOnLogout {

  /** The screen this view model belongs to. */
  public static final String VIEW_NAME = ViewNames.REALIZED_GAINS;

  /** The property name sent to listeners when the state changes. */
  public static final String STATE_PROPERTY = "state";

  /** Creates the view model with nothing loaded. */
  public RealizedGainsViewModel() {
    super(VIEW_NAME);
    super.setState(RealizedGainsState.EMPTY);
  }

  /**
   * Replaces the state and tells the screen to redraw.
   *
   * @param newState what the screen should show
   * @throws NullPointerException if {@code newState} is null
   */
  @Override
  public void setState(RealizedGainsState newState) {
    super.setState(Objects.requireNonNull(newState, "newState"));
    firePropertyChanged(STATE_PROPERTY);
  }

  /** Forgets the user's sales, so the next user never sees them. */
  @Override
  public void clearUserData() {
    setState(RealizedGainsState.EMPTY);
  }
}
