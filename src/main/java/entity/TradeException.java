package entity;

/**
 * Thrown when an illegal trade operation is attempted.
 */
public class TradeException extends RuntimeException {

  /** Cases that could cause a failure with trade. */
  public enum Reason {
    /** Selling more shares than the account holds, for example after a sale in between. */
    SELL_LESS_THAN_HELD,
    /** The trade belongs to another account. */
    ACCOUNT_ID_DOESNT_MATCH,
    /** A sell given to addPosition, or a buy to popPosition. */
    WRONG_SIDE,
    /** Selling a ticker the account holds no shares of. */
    SELLER_DOES_NOT_HOLD_TICKER,
    /** The sale's cost no longer fits the position. */
    COST_DOESNT_MATCH
  }

  private final Reason reason;

  public TradeException(Reason reason, String message) {
    super(message);
    this.reason = reason;
  }

  /**
   * Returns why the trade was refused.
   *
   * @return the reason
   */
  public Reason getReason() {
    return reason;
  }
}
