package usecase.sell;

import entity.Account;
import entity.JournalEntry;
import entity.Order;
import entity.Trade;
import java.util.List;
import java.util.Optional;
import usecase.buy.DuplicateOrderException;
import usecase.tradehistory.TradeHistoryFilter;

/**
 * The data the sell use case reads and saves. The methods have the same signatures as the buy
 * use case's, so the in-memory and SQLite data stores cover both with one method each.
 */
public interface SellDataAccessInterface {

  /**
   * Checks whether an order with this id was already saved, whatever its status.
   *
   * @param orderId the order id to look for
   * @return {@code true} if an order with this id exists
   */
  boolean existsByOrderId(String orderId);

  /**
   * Finds the trading account that belongs to a user, with the positions it holds.
   *
   * @param userId the id of the logged-in user
   * @return the user's account, or empty if they have none
   */
  Optional<Account> findAccountByUserId(String userId);

  /**
   * Returns every journal entry posted to an account, so its cash balance can be calculated.
   *
   * @param accountId the account whose entries are wanted
   * @return the account's journal entries, or an empty list if there are none
   */
  List<JournalEntry> findJournalEntries(String accountId);

  /**
   * Finds an account's trades that match the filter, so the buy commissions of the shares
   * sold can be taken off the realized gain.
   *
   * @param filter the account, and the optional ticker and date limits
   * @return the matching trades, oldest first; an empty list if there are none
   */
  List<Trade> findTrades(TradeHistoryFilter filter);

  /**
   * Saves a filled sell all-or-nothing: the order, the trade, the account's position and the
   * journal entry are either all saved or none of them are. For a SELL order the store takes
   * the trade's shares off the position, and removes the position when none are left.
   *
   * @param order the filled sell order
   * @param trade the trade that filled it; its account id is the account that sold
   * @param journalEntry the ledger entry that moves the cash
   * @throws DuplicateOrderException if an order with the same id was already saved; nothing
   *     is saved in that case
   */
  void executeTrade(Order order, Trade trade, JournalEntry journalEntry);

  /**
   * Saves an order that was rejected, so it shows in the order history and its id can't be
   * used again. Nothing else changes.
   *
   * @param order the rejected order, which names the account that placed it
   * @throws DuplicateOrderException if an order with the same id was already saved
   */
  void saveRejectedOrder(Order order);
}
