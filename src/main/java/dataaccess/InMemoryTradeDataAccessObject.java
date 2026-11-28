package dataaccess;

import entity.Account;
import entity.Trade;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import usecase.tradehistory.TradeHistoryDataAccessInterface;
import usecase.tradehistory.TradeHistoryFilter;

/**
 * Keeps trades in memory, so nothing is saved after the app closes. Used until the SQLite
 * version arrives, and in tests. Buy and sell call {@link #save} for every trade they make.
 */
public class InMemoryTradeDataAccessObject implements TradeHistoryDataAccessInterface {

  private final InMemoryUserDataAccessObject users;
  private final List<Trade> trades = new CopyOnWriteArrayList<>();

  /**
   * Creates an empty store.
   *
   * @param users where accounts are looked up
   * @throws NullPointerException if {@code users} is null
   */
  public InMemoryTradeDataAccessObject(InMemoryUserDataAccessObject users) {
    this.users = Objects.requireNonNull(users, "users");
  }

  /**
   * Saves a trade.
   *
   * @param trade the trade to keep
   * @throws NullPointerException if {@code trade} is null
   */
  public void save(Trade trade) {
    trades.add(Objects.requireNonNull(trade, "trade"));
  }

  @Override
  public Optional<String> findAccountIdByUserId(String userId) {
    return users.findAccountByUserId(userId).map(Account::getId);
  }

  @Override
  public List<Trade> findTrades(TradeHistoryFilter filter) {
    return trades.stream()
        .filter(t -> t.buyerId().equals(filter.accountId()))
        .filter(t -> filter.ticker() == null || t.ticker().equals(filter.ticker()))
        .filter(t -> filter.from() == null
            || (t.soldAt() != null && !t.soldAt().isBefore(filter.from())))
        .filter(t -> filter.toExclusive() == null
            || (t.soldAt() != null && t.soldAt().isBefore(filter.toExclusive())))
        .toList();
  }
}
