package usecase.tradehistory;

import entity.Trade;
import java.util.List;
import java.util.Optional;

/** What the trade history use case needs from storage. */
public interface TradeHistoryDataAccessInterface {

  /**
   * Finds the trading account that belongs to a user.
   *
   * @param userId the id of the logged-in user
   * @return the account's id, or an empty {@code Optional} if the user has no account
   */
  Optional<String> findAccountIdByUserId(String userId);

  /**
   * Finds trades matching the filter.
   *
   * @param filter the filter
   * @return matching trades, in any order
   */
  List<Trade> findTrades(TradeHistoryFilter filter);
}
