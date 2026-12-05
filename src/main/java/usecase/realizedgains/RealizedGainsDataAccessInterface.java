package usecase.realizedgains;

import entity.Account;
import entity.JournalEntry;
import entity.Trade;
import java.util.List;
import java.util.Optional;
import usecase.tradehistory.TradeHistoryFilter;

/**
 * The data the realized gains report reads. The methods have the same signatures as the
 * trade history, buy and sell use cases', so the in-memory and SQLite data stores already
 * cover all of them.
 */
public interface RealizedGainsDataAccessInterface {

  /**
   * Finds the trading account that belongs to a user.
   *
   * @param userId the id of the logged-in user
   * @return the user's account, or empty if they have none
   */
  Optional<Account> findAccountByUserId(String userId);

  /**
   * Finds an account's trades that match the filter.
   *
   * @param filter the account, and the optional ticker and date limits
   * @return the matching trades, oldest first; an empty list if there are none
   */
  List<Trade> findTrades(TradeHistoryFilter filter);

  /**
   * Returns every journal entry posted to an account, so the cost and gain of each sale can
   * be read from the ledger.
   *
   * @param accountId the account whose entries are wanted
   * @return the account's journal entries, or an empty list if there are none
   */
  List<JournalEntry> findJournalEntries(String accountId);
}
