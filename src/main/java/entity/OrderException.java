package entity;

/**
 * Thrown when trying to set an illegal value to Order, or to move an Order into a status
 * it can't reach from its current one.
 */
public class OrderException extends RuntimeException {

  /** Cases that could cause a failure with order. */
  public enum Reason {
    ALREADY_FILLED,
    ALREADY_REJECTED,
    INVALID_QUANTITY,
    MISSING_SIDE
  }

  private final Reason reason;

  /**
   * Creates the exception.
   *
   * @param message what was wrong with the entry
   */
  public OrderException(Reason reason, String message) {
    super(message);
    this.reason = reason;

  }

  public Reason getReason() {
    return reason;
  }
}
