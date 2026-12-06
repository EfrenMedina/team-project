package usecase.watchlist;

import entity.User;
import entity.Watchlist;
import java.util.Objects;
import java.util.Optional;
import usecase.shared.SessionHolder;
import usecase.shared.StockDataGateway;

/**
 * Adds a stock to the logged-in user's watchlist. A stock already on the list and a 51st
 * stock are refused, and the list is left as it was.
 */
public class AddToWatchlistInteractor implements AddToWatchlistInputBoundary {

  /** Shown when nobody is logged in. */
  public static final String NOT_LOGGED_IN = ListWatchlistInteractor.NOT_LOGGED_IN;

  /** Shown when no stock was given. */
  public static final String MISSING_TICKER = "Choose a stock to add";

  /** Shown when the stock is already on the list; {@code %s} is the ticker. */
  public static final String ALREADY_ON = "%s is already on your watchlist";

  /** Shown when the list is full. */
  public static final String FULL = "Your watchlist is full (" + Watchlist.MAX_SIZE
      + " stocks). Remove one to add another";

  /** Shown after adding; {@code %s} is the ticker. */
  public static final String ADDED = "Added %s to your watchlist";

  private final WatchlistDataAccessInterface dataAccess;
  private final WatchlistOutputBoundary presenter;
  private final WatchlistQuotes quotes;
  private final SessionHolder sessionHolder;

  /**
   * Creates the interactor.
   *
   * @param dataAccess reads and saves each user's watchlist
   * @param presenter receives the outcome
   * @param stockData gives each stock's current price
   * @param sessionHolder says who is logged in
   * @throws NullPointerException if any argument is null
   */
  public AddToWatchlistInteractor(
      WatchlistDataAccessInterface dataAccess,
      WatchlistOutputBoundary presenter,
      StockDataGateway stockData,
      SessionHolder sessionHolder) {
    this.dataAccess = Objects.requireNonNull(dataAccess, "dataAccess");
    this.presenter = Objects.requireNonNull(presenter, "presenter");
    this.quotes = new WatchlistQuotes(stockData);
    this.sessionHolder = Objects.requireNonNull(sessionHolder, "sessionHolder");
  }

  @Override
  public void execute(WatchlistInputData inputData) {
    Optional<User> user = sessionHolder.currentUser();
    if (user.isEmpty()) {
      presenter.prepareFailView(NOT_LOGGED_IN);
      return;
    }
    String ticker = Watchlist.normalise(inputData.ticker());
    if (ticker.isEmpty()) {
      presenter.prepareFailView(MISSING_TICKER);
      return;
    }
    String userId = user.get().id();
    Watchlist watchlist = dataAccess.findWatchlist(userId);
    switch (watchlist.add(ticker)) {
      case ALREADY_ON -> presenter.prepareFailView(String.format(ALREADY_ON, ticker));
      case FULL -> presenter.prepareFailView(FULL);
      default -> {
        // ADDED, the only other result
        dataAccess.saveWatchlist(userId, watchlist);
        WatchlistOutputData output =
            new WatchlistOutputData(quotes.fetch(watchlist), String.format(ADDED, ticker));
        // The user may have logged out (or someone else logged in) while the prices were
        // fetched. Showing them now would put the last user's watchlist back on screen.
        if (sessionHolder.isCurrentUser(userId)) {
          presenter.prepareSuccessView(output);
        }
      }
    }
  }
}
