package usecase.realizedgains;

import entity.Money;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * The realized gains report: one row per sale and the totals.
 *
 * <p>Percentages are already multiplied by 100 and rounded to two decimal places, so
 * {@code 2.80} means 2.80%. Gains are after fees: the sale's commission and the buy
 * commissions of the shares sold are taken off.
 *
 * @param year the year shown, or null for all time
 * @param sales the sales in that year, newest first
 * @param bySymbol the net gain of each ticker sold, largest gain first
 * @param totalProceeds what every sale was sold for, added up
 * @param totalCostBasis the cost base of every share sold, added up
 * @param totalFees the buy and sell commissions of every sale, added up
 * @param netGain the realized gains minus the realized losses, after fees
 * @param returnPercent the net gain as a percentage of the total cost basis
 * @param gains the gains of the sales that made money, added up
 * @param gainCount how many sales made money
 * @param losses the losses of the sales that lost money, added up; zero or less
 * @param lossCount how many sales lost money
 * @param years every year with a sale, newest first, for choosing another year
 */
public record RealizedGainsOutputData(
    Integer year,
    List<Sale> sales,
    List<SymbolGain> bySymbol,
    Money totalProceeds,
    Money totalCostBasis,
    Money totalFees,
    Money netGain,
    BigDecimal returnPercent,
    Money gains,
    int gainCount,
    Money losses,
    int lossCount,
    List<Integer> years) {

  /**
   * Creates the output data.
   *
   * @throws NullPointerException if any list is null
   */
  public RealizedGainsOutputData {
    sales = List.copyOf(Objects.requireNonNull(sales, "sales"));
    bySymbol = List.copyOf(Objects.requireNonNull(bySymbol, "bySymbol"));
    years = List.copyOf(Objects.requireNonNull(years, "years"));
  }

  /**
   * One sale.
   *
   * @param soldAt when the shares were sold
   * @param ticker the stock's ticker
   * @param quantity how many shares were sold
   * @param proceeds the price times the quantity, before the fee
   * @param costBasis the average cost of the shares sold, from the sale's journal entry
   * @param fees the sale's commission plus the buy commissions of the shares sold
   * @param gain proceeds minus cost basis minus fees; negative for a loss
   * @param returnPercent the gain as a percentage of the cost basis
   */
  public record Sale(
      Instant soldAt,
      String ticker,
      long quantity,
      Money proceeds,
      Money costBasis,
      Money fees,
      Money gain,
      BigDecimal returnPercent) {
  }

  /**
   * The net realized gain of one ticker.
   *
   * @param ticker the stock's ticker
   * @param gain the gains minus the losses of its sales; negative for a net loss
   */
  public record SymbolGain(String ticker, Money gain) {
  }
}
