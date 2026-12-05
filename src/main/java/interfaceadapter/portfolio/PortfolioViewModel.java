package interfaceadapter.portfolio;

import interfaceadapter.ClearedOnLogout;
import interfaceadapter.ViewModel;
import interfaceadapter.ViewNames;
import java.util.Objects;

/**
 * Holds the Portfolio screen's state. The presenter sets it, and the screen redraws whenever
 * it changes.
 */
public class PortfolioViewModel extends ViewModel<PortfolioState> implements ClearedOnLogout {

  /** The screen this view model belongs to. */
  public static final String VIEW_NAME = ViewNames.PORTFOLIO;

  /** The property name sent to listeners when the state changes. */
  public static final String STATE_PROPERTY = "state";

  /** Creates the view model with nothing loaded. */
  public PortfolioViewModel() {
    super(VIEW_NAME);
    super.setState(PortfolioState.EMPTY);
  }

  /**
   * Replaces the state and tells the screen to redraw.
   *
   * @param newState what the screen should show
   * @throws NullPointerException if {@code newState} is null
   */
  @Override
  public void setState(PortfolioState newState) {
    super.setState(Objects.requireNonNull(newState, "newState"));
    firePropertyChanged(STATE_PROPERTY);
  }

  /** Forgets the user's portfolio, so the next user never sees it. */
  @Override
  public void clearUserData() {
    setState(PortfolioState.EMPTY);
  }
}
