package usecase.portfolio;

import entity.Money;
import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

/**
 * The logged-in user's portfolio: cash, each holding and the totals.
 *
 * <p>Percentages are already multiplied by 100 and rounded to two decimal places, so
 * {@code 1.09} means 1.09%. A holding whose price couldn't be fetched is counted at what was
 * paid for it, so the totals still add up; its tickers are listed in {@code unpricedTickers}.
 *
 * @param holdings one per ticker held, sorted by ticker
 * @param cash the cash in the account, from the ledger
 * @param stocksValue the market value of every holding added up
 * @param totalCost what was paid for the shares still held (their adjusted cost base)
 * @param unrealizedGain stocks value minus total cost; negative for a loss
 * @param unrealizedPercent the unrealized gain as a percentage of the total cost
 * @param todayChange how much the holdings moved since yesterday's close
 * @param todayPercent today's change as a percentage of yesterday's total value
 * @param totalValue cash plus stocks value
 * @param allTimeGain total value minus the money deposited; negative for a loss
 * @param allTimePercent the all-time gain as a percentage of the money deposited
 * @param realizedGain the gains and losses already locked in by selling, after commissions
 * @param unpricedTickers the tickers whose price couldn't be fetched, sorted
 */
public record PortfolioOutputData(
    List<Holding> holdings,
    Money cash,
    Money stocksValue,
    Money totalCost,
    Money unrealizedGain,
    BigDecimal unrealizedPercent,
    Money todayChange,
    BigDecimal todayPercent,
    Money totalValue,
    Money allTimeGain,
    BigDecimal allTimePercent,
    Money realizedGain,
    List<String> unpricedTickers) {

  /**
   * Creates the output data.
   *
   * @throws NullPointerException if {@code holdings} or {@code unpricedTickers} is null
   */
  public PortfolioOutputData {
    holdings = List.copyOf(Objects.requireNonNull(holdings, "holdings"));
    unpricedTickers = List.copyOf(Objects.requireNonNull(unpricedTickers, "unpricedTickers"));
  }

  /**
   * One ticker the account holds.
   *
   * <p>If its price couldn't be fetched, {@code price}, {@code todayChange},
   * {@code unrealizedGain} and {@code returnPercent} are null and {@code marketValue} is the
   * total cost.
   *
   * @param ticker the stock's ticker
   * @param quantity how many shares are held
   * @param averageCost the adjusted cost base divided by the quantity
   * @param totalCost the adjusted cost base: what was paid for the shares still held
   * @param price the latest price of one share, or null if it couldn't be fetched
   * @param marketValue the price times the quantity
   * @param todayChange how much the holding moved since yesterday's close, or null
   * @param unrealizedGain market value minus total cost, or null
   * @param returnPercent the unrealized gain as a percentage of the total cost, or null
   */
  public record Holding(
      String ticker,
      long quantity,
      Money averageCost,
      Money totalCost,
      Money price,
      Money marketValue,
      Money todayChange,
      Money unrealizedGain,
      BigDecimal returnPercent) {

    /**
     * Returns whether the holding's latest price was fetched.
     *
     * @return false if it is counted at cost because its price couldn't be fetched
     */
    public boolean isPriced() {
      return price != null;
    }
  }
}
