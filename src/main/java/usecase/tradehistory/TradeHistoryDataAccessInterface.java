package usecase.tradehistory;

import entity.Account;
import entity.Trade;
import java.util.List;
import java.util.Optional;

/**
 * The data the trade history use case reads. The in-memory and SQLite data stores both
 * implement it, so the use case works the same with either.
 */
public interface TradeHistoryDataAccessInterface {

  /**
   * Finds the trading account that belongs to a user. Same signature as the buy use case's
   * method, so one store method covers both.
   *
   * @param userId the id of the logged-in user
   * @return the user's account, or empty if they have none
   */
  Optional<Account> findAccountByUserId(String userId);

  /**
   * Finds the trades that match the filter.
   *
   * @param filter which account's trades to read, and the optional ticker and date limits
   * @return the matching trades, in any order; an empty list if there are none
   */
  List<Trade> findTrades(TradeHistoryFilter filter);
}
