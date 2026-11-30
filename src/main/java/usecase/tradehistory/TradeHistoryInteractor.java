package usecase.tradehistory;

import entity.Account;
import entity.Trade;
import entity.User;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import usecase.shared.SessionHolder;

/**
 * Lists the logged-in user's trades, filtered, newest first. Days in the date filter are
 * whole UTC days, and both ends are included.
 *
 * <p>The trades are saved by the buy use case (and later sell) through
 * {@code executeTrade}; this use case only reads them.
 */
public class TradeHistoryInteractor implements TradeHistoryInputBoundary {

  /** Shown when the start date is after the end date. */
  public static final String START_AFTER_END = "The start date must not be after the end date.";

  /** Shown when nobody is logged in. */
  public static final String NOT_LOGGED_IN = "Please log in to see your trades.";

  /** Shown when the logged-in user has no trading account. */
  public static final String NO_ACCOUNT = "No account was found for this user.";

  /** Newest first; a trade with no time goes last. */
  private static final Comparator<TradeHistoryOutputData.Row> NEWEST_FIRST =
      Comparator.comparing(
          TradeHistoryOutputData.Row::soldAt,
          Comparator.nullsLast(Comparator.<Instant>reverseOrder()));

  private final TradeHistoryDataAccessInterface dataAccess;
  private final TradeHistoryOutputBoundary presenter;
  private final SessionHolder sessionHolder;

  /**
   * Creates the interactor.
   *
   * @param dataAccess where accounts and trades are read from
   * @param presenter where the result is sent
   * @param sessionHolder tells whose trades to list
   * @throws NullPointerException if any argument is null
   */
  public TradeHistoryInteractor(
      TradeHistoryDataAccessInterface dataAccess,
      TradeHistoryOutputBoundary presenter,
      SessionHolder sessionHolder) {
    this.dataAccess = Objects.requireNonNull(dataAccess, "dataAccess");
    this.presenter = Objects.requireNonNull(presenter, "presenter");
    this.sessionHolder = Objects.requireNonNull(sessionHolder, "sessionHolder");
  }

  @Override
  public void execute(TradeHistoryInputData inputData) {
    LocalDate from = inputData.from();
    LocalDate to = inputData.to();
    if (from != null && to != null && from.isAfter(to)) {
      presenter.prepareFailView(START_AFTER_END);
      return;
    }

    Optional<User> user = sessionHolder.currentUser();
    if (user.isEmpty()) {
      presenter.prepareFailView(NOT_LOGGED_IN);
      return;
    }
    String userId = user.get().id();
    Optional<Account> account = dataAccess.findAccountByUserId(userId);
    if (account.isEmpty()) {
      presenter.prepareFailView(NO_ACCOUNT);
      return;
    }

    String ticker = normaliseTicker(inputData.ticker());
    TradeHistoryFilter filter =
        new TradeHistoryFilter(account.get().getId(), ticker, startOf(from), endOf(to));
    List<TradeHistoryOutputData.Row> rows = dataAccess.findTrades(filter).stream()
        .map(TradeHistoryInteractor::toRow)
        .sorted(NEWEST_FIRST)
        .toList();
    boolean filtered = ticker != null || from != null || to != null;

    // The user may have logged out (or someone else logged in) while the trades were read in
    // the background. Showing them now would put the last user's trades back on screen.
    if (!isStillLoggedIn(userId)) {
      return;
    }
    presenter.prepareSuccessView(new TradeHistoryOutputData(rows, filtered));
  }

  private boolean isStillLoggedIn(String userId) {
    return sessionHolder.currentUser().map(User::id).filter(userId::equals).isPresent();
  }

  private static String normaliseTicker(String ticker) {
    if (ticker == null || ticker.isBlank()) {
      return null;
    }
    return ticker.strip().toUpperCase(Locale.ROOT);
  }

  /** Midnight UTC at the start of the day, or null. */
  private static Instant startOf(LocalDate day) {
    return day == null ? null : day.atStartOfDay(ZoneOffset.UTC).toInstant();
  }

  /** Midnight UTC after the day, so the whole last day is included, or null. */
  private static Instant endOf(LocalDate day) {
    return day == null ? null : day.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
  }

  private static TradeHistoryOutputData.Row toRow(Trade trade) {
    return new TradeHistoryOutputData.Row(
        trade.id(), trade.ticker(), trade.quantity(), trade.pricePerShare(), trade.total(),
        trade.soldAt());
  }
}
