package usecase.sell;

import entity.Money;

/**
 * The result of a filled sell order, passed to the presenter. It carries numbers, not a
 * message, so the presenter decides how the confirmation is worded.
 *
 * @param ticker the stock symbol that was sold, in upper case
 * @param shares the number of whole shares sold
 * @param pricePerShare the market price each share was sold at
 * @param proceeds what the shares sold for: {@code shares * pricePerShare}
 * @param commission the fee charged for the trade, booked as Commission expense
 * @param costRemoved what the sold shares had cost, at the position's average cost
 * @param realizedGain {@code proceeds - costRemoved}, less this sale's commission and the buy
 *     commissions of the shares sold; negative for a loss
 * @param cashAfter the account's cash balance after the sell, read from the ledger
 * @param sharesLeft how many shares of the stock the account still holds
 */
public record SellOutputData(
    String ticker,
    long shares,
    Money pricePerShare,
    Money proceeds,
    Money commission,
    Money costRemoved,
    Money realizedGain,
    Money cashAfter,
    long sharesLeft) {}
