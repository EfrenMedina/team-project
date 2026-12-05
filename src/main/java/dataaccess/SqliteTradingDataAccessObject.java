package dataaccess;

import entity.Account;
import entity.JournalEntry;
import entity.Order;
import entity.OrderSide;
import entity.OrderStatus;
import entity.Trade;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import usecase.buy.BuyDataAccessInterface;
import usecase.buy.DuplicateOrderException;
import usecase.portfolio.PortfolioDataAccessInterface;
import usecase.realizedgains.RealizedGainsDataAccessInterface;
import usecase.sell.SellDataAccessInterface;
import usecase.tradehistory.TradeHistoryDataAccessInterface;
import usecase.tradehistory.TradeHistoryFilter;

/**
 * Keeps orders, trades, positions and journal entries in SQLite, for buying, selling, the
 * trade history and the portfolio.
 */
public class SqliteTradingDataAccessObject
    implements BuyDataAccessInterface, SellDataAccessInterface, TradeHistoryDataAccessInterface,
    PortfolioDataAccessInterface, RealizedGainsDataAccessInterface {

  private final SqliteDatabase database;
  private final AccountsTable accounts = new AccountsTable();
  private final OrdersTable orders = new OrdersTable();
  private final TradesTable trades = new TradesTable();
  private final JournalEntriesTable journalEntries = new JournalEntriesTable();

  /**
   * Creates the data access object.
   *
   * @param database where everything is kept
   * @throws NullPointerException if {@code database} is null
   */
  public SqliteTradingDataAccessObject(SqliteDatabase database) {
    this.database = Objects.requireNonNull(database, "database");
  }

  /**
   * Checks whether an order with this id was already saved, filled or rejected.
   *
   * @param orderId the order id to look for
   * @return {@code true} if an order with this id exists
   * @throws DatabaseException if the database fails
   */
  @Override
  public boolean existsByOrderId(String orderId) {
    return database.read(connection -> orders.existsById(connection, orderId));
  }

  /**
   * Finds the trading account that belongs to a user. Each call returns a new object, so
   * changing it doesn't change what is saved.
   *
   * @param userId the id of the logged-in user
   * @return the user's account, or empty if they have none
   * @throws DatabaseException if the database fails
   */
  @Override
  public Optional<Account> findAccountByUserId(String userId) {
    return database.read(connection -> accounts.findByUserId(connection, userId));
  }

  /**
   * Returns every journal entry posted to an account, oldest first.
   *
   * @param accountId the account whose entries are wanted
   * @return the account's journal entries, or an empty list if there are none
   * @throws DatabaseException if the database fails
   */
  @Override
  public List<JournalEntry> findJournalEntries(String accountId) {
    return database.read(connection -> journalEntries.findByAccountId(connection, accountId));
  }

  /**
   * Saves a filled buy or sell all-or-nothing: the order, the trade, the position and the
   * journal entry are saved in one transaction, so a failure at any point leaves nothing
   * behind. A buy adds the shares to the position; a sell takes them off at the cost its
   * journal entry records, and deletes the position's row when none are left.
   *
   * @param order the filled order
   * @param trade the trade that filled it
   * @param journalEntry the ledger entry that moves the cash
   * @throws DuplicateOrderException if an order with the same id was already saved; nothing
   *     is saved
   * @throws IllegalArgumentException if the order isn't filled, or the trade or the entry
   *     doesn't match it; nothing is saved
   * @throws entity.TradeException if a sell is for more shares than the account holds;
   *     nothing is saved
   * @throws DatabaseException if the database fails, or the account doesn't exist; nothing is
   *     saved
   */
  @Override
  public void executeTrade(Order order, Trade trade, JournalEntry journalEntry) {
    Objects.requireNonNull(order, "order");
    Objects.requireNonNull(trade, "trade");
    Objects.requireNonNull(journalEntry, "journalEntry");
    requireFilled(order);
    requireSameTrade(order, trade, journalEntry);
    database.inTransaction(connection -> {
      orders.insert(connection, order);
      trades.insert(connection, trade, order.getId());
      if (order.getSide() == OrderSide.SELL) {
        accounts.removeShares(
            connection, order.getAccountId(), trade, SaleCost.of(journalEntry));
      } else {
        accounts.addShares(connection, order.getAccountId(), trade);
      }
      journalEntries.insert(connection, journalEntry, trade.id());
    });
  }

  /**
   * Saves a rejected order, so its id can't be used again. Nothing else changes.
   *
   * @param order the rejected order
   * @throws DuplicateOrderException if an order with the same id was already saved
   * @throws DatabaseException if the database fails, or the account doesn't exist
   */
  @Override
  public void saveRejectedOrder(Order order) {
    Objects.requireNonNull(order, "order");
    database.inTransaction(connection -> orders.insert(connection, order));
  }

  /**
   * Finds an account's trades that match the filter.
   *
   * @param filter the account, and the optional ticker and date limits
   * @return the matching trades, oldest first; an empty list if there are none
   * @throws DatabaseException if the database fails
   */
  @Override
  public List<Trade> findTrades(TradeHistoryFilter filter) {
    Objects.requireNonNull(filter, "filter");
    return database.read(connection -> trades.find(connection, filter));
  }

  /** Refuses an order that wasn't filled, or has no side, so no shares move by mistake. */
  private static void requireFilled(Order order) {
    if (order.getSide() == null || order.getStatus() != OrderStatus.FILLED) {
      throw new IllegalArgumentException("Not a filled order: order " + order.getId() + " is "
          + order.getStatus() + " " + order.getSide());
    }
  }

  /**
   * Refuses a trade or entry that doesn't belong to the order. The tables keep the account,
   * side, ticker and quantity only once, with the order, so a difference would be lost silently.
   */
  private static void requireSameTrade(Order order, Trade trade, JournalEntry journalEntry) {
    boolean matches = trade.accountId().equals(order.getAccountId())
        && trade.side() == order.getSide()
        && trade.ticker().equals(order.getTicker())
        && trade.quantity() == order.getAmount()
        && journalEntry.accountId().equals(order.getAccountId());
    if (!matches) {
      throw new IllegalArgumentException(
          "The trade or the journal entry doesn't match order " + order.getId());
    }
  }
}
