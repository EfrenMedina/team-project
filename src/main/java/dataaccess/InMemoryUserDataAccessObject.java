package dataaccess;

import entity.Account;
import entity.JournalEntry;
import entity.Order;
import entity.OrderSide;
import entity.Trade;
import entity.User;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import usecase.buy.BuyDataAccessInterface;
import usecase.buy.DuplicateOrderException;
import usecase.login.LoginUserDataAccessInterface;
import usecase.portfolio.PortfolioDataAccessInterface;
import usecase.realizedgains.RealizedGainsDataAccessInterface;
import usecase.sell.SellDataAccessInterface;
import usecase.signup.SignupUserDataAccessInterface;
import usecase.tradehistory.TradeHistoryDataAccessInterface;
import usecase.tradehistory.TradeHistoryFilter;

/**
 * Keeps users, their accounts, their journal entries, their orders and their trades in
 * memory, so nothing is saved after the app closes. Used in {@code fake} data mode and in tests,
 * where it needs no files. In {@code real} mode the app uses the SQLite data access objects.
 *
 * <p>Users are stored under their lowercase username, so "Alice" and "alice" count as the
 * same name.
 *
 * <p>Every public method is {@code synchronized}, so only one runs at a time. Use cases run
 * in the background, and without this two of them could read and change the maps at the
 * same moment; for example, two buys with the same order id could both pass the duplicate
 * check.
 */
public class InMemoryUserDataAccessObject
    implements SignupUserDataAccessInterface, LoginUserDataAccessInterface,
    BuyDataAccessInterface, SellDataAccessInterface, TradeHistoryDataAccessInterface,
    PortfolioDataAccessInterface, RealizedGainsDataAccessInterface {

  /** Every saved user, keyed by lowercase username. */
  private final Map<String, User> usersByUsername = new HashMap<>();

  /** Every saved account, keyed by account id. */
  private final Map<String, Account> accountsById = new HashMap<>();

  /** Every journal entry, in the order it was saved. */
  private final List<JournalEntry> entries = new ArrayList<>();

  /** Every saved order, filled or rejected, keyed by order id. */
  private final Map<String, Order> ordersById = new HashMap<>();

  /** Every trade, in the order it was saved. */
  private final List<Trade> trades = new ArrayList<>();

  /**
   * Returns whether a user with this username already exists, ignoring case.
   *
   * @param username the username to look for
   * @return true if the username is taken
   */
  @Override
  public synchronized boolean existsByUsername(String username) {
    return usersByUsername.containsKey(key(username));
  }

  /**
   * Saves a new user together with their account and opening deposit. All three are saved,
   * or none is.
   *
   * @param user the user to save
   * @param account the user's trading account
   * @param openingDeposit the journal entry that puts the starting cash in the account
   * @throws IllegalStateException if a user with the same username (ignoring case) already
   *     exists; nothing is saved
   */
  @Override
  public synchronized void saveNewUser(User user, Account account, JournalEntry openingDeposit) {
    Objects.requireNonNull(user, "user");
    Objects.requireNonNull(account, "account");
    Objects.requireNonNull(openingDeposit, "openingDeposit");
    String key = key(user.username());
    // Check before storing anything, so a clash leaves nothing half-saved.
    if (usersByUsername.containsKey(key)) {
      throw new IllegalStateException("Username already taken: " + user.username());
    }
    usersByUsername.put(key, user);
    accountsById.put(account.getId(), account);
    entries.add(openingDeposit);
  }

  /**
   * Finds the user with this username, ignoring case.
   *
   * @param username the username to look for
   * @return the user, or an empty {@code Optional} if nobody has that username
   */
  @Override
  public synchronized Optional<User> findByUsername(String username) {
    return Optional.ofNullable(usersByUsername.get(key(username)));
  }

  /**
   * Checks whether an order with this id was already saved, filled or rejected.
   *
   * @param orderId the order id to look for
   * @return {@code true} if an order with this id exists
   */
  @Override
  public synchronized boolean existsByOrderId(String orderId) {
    return ordersById.containsKey(orderId);
  }

  /**
   * Finds the trading account that belongs to a user.
   *
   * @param userId the id of the logged-in user
   * @return the user's account, or empty if they have none
   */
  @Override
  public synchronized Optional<Account> findAccountByUserId(String userId) {
    for (Account account : accountsById.values()) {
      if (account.getUserId().equals(userId)) {
        return Optional.of(account);
      }
    }
    return Optional.empty();
  }

  /**
   * Returns every journal entry posted to an account, oldest first.
   *
   * @param accountId the account whose entries are wanted
   * @return a copy of the account's journal entries, or an empty list if there are none
   */
  @Override
  public synchronized List<JournalEntry> findJournalEntries(String accountId) {
    List<JournalEntry> found = new ArrayList<>();
    for (JournalEntry entry : entries) {
      if (entry.accountId().equals(accountId)) {
        found.add(entry);
      }
    }
    return found;
  }

  /**
   * Saves a filled buy or sell all-or-nothing: the order, the trade, the position and the
   * journal entry. Everything is checked first, so a refused order leaves nothing half-saved,
   * and the position only changes after the duplicate check has passed. A buy adds the shares
   * to the position; a sell takes them off at the cost its journal entry records, and removes
   * the position when none are left.
   *
   * @param order the filled order
   * @param trade the trade that filled it
   * @param journalEntry the ledger entry that moves the cash
   * @throws DuplicateOrderException if an order with the same id was already saved; nothing
   *     is saved
   * @throws IllegalStateException if the order's account doesn't exist; nothing is saved
   * @throws entity.TradeException if a sell is for more shares than the account holds;
   *     nothing is saved
   */
  @Override
  public synchronized void executeTrade(Order order, Trade trade, JournalEntry journalEntry) {
    Objects.requireNonNull(order, "order");
    Objects.requireNonNull(trade, "trade");
    Objects.requireNonNull(journalEntry, "journalEntry");
    // Check before storing anything, so a refused order leaves nothing half-saved.
    if (ordersById.containsKey(order.getId())) {
      throw new DuplicateOrderException(order.getId());
    }
    Account account = accountsById.get(order.getAccountId());
    if (account == null) {
      throw new IllegalStateException("No account with id " + order.getAccountId());
    }
    if (order.getSide() == OrderSide.SELL) {
      // Takes off the cost the entry records, so the ledger and the position always match.
      // Checks everything before changing anything, and throws if it doesn't fit.
      account.popPosition(trade, SaleCost.of(journalEntry));
    } else {
      account.addPosition(trade);
    }
    ordersById.put(order.getId(), order);
    trades.add(trade);
    entries.add(journalEntry);
  }

  /**
   * Saves a rejected order, so its id can't be used again. Nothing else changes.
   *
   * @param order the rejected order
   * @throws DuplicateOrderException if an order with the same id was already saved
   */
  @Override
  public synchronized void saveRejectedOrder(Order order) {
    Objects.requireNonNull(order, "order");
    if (ordersById.containsKey(order.getId())) {
      throw new DuplicateOrderException(order.getId());
    }
    ordersById.put(order.getId(), order);
  }

  /**
   * Finds an account's trades that match the filter. A trade belongs to the account named by
   * its account id, which is what {@link #executeTrade} saves for buys and sells alike.
   *
   * @param filter the account, and the optional ticker and date limits
   * @return a copy of the matching trades, oldest first; an empty list if there are none
   */
  @Override
  public synchronized List<Trade> findTrades(TradeHistoryFilter filter) {
    Objects.requireNonNull(filter, "filter");
    List<Trade> found = new ArrayList<>();
    for (Trade trade : trades) {
      if (matches(trade, filter)) {
        found.add(trade);
      }
    }
    return found;
  }

  /**
   * Checks one trade against a filter. A trade with no time is left out whenever a date limit
   * is set, because it can't be placed in the range.
   */
  private static boolean matches(Trade trade, TradeHistoryFilter filter) {
    if (!trade.accountId().equals(filter.accountId())) {
      return false;
    }
    if (filter.ticker() != null && !trade.ticker().equals(filter.ticker())) {
      return false;
    }
    Instant soldAt = trade.soldAt();
    if (filter.from() != null && (soldAt == null || soldAt.isBefore(filter.from()))) {
      return false;
    }
    return filter.toExclusive() == null
        || (soldAt != null && soldAt.isBefore(filter.toExclusive()));
  }

  /**
   * Returns the map key for a username.
   *
   * @param username the username as typed
   * @return the username in lowercase
   */
  private static String key(String username) {
    // Locale.ROOT gives the same result on every computer; in a Turkish locale, for
    // example, "I".toLowerCase() is a dotless "ı", not "i".
    return username.toLowerCase(Locale.ROOT);
  }
}
