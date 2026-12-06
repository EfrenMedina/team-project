package entity;

/**
 * A buy or sell order for a single ticker.
 *
 * <p>An order starts out {@link OrderStatus#PENDING}, and its side and amount can only be changed
 * while it is still pending. It is then either filled or rejected, after which the setters leave
 * it unchanged.
 */
public class Order {
  private final String id;
  private final String accountId;
  private final String ticker;
  private OrderSide side;
  private long amount;
  private OrderStatus status;

  /**
   * Creates a new pending order.
   *
   * @param id unique identifier for this order
   * @param accountId id of the account that placed the order
   * @param ticker symbol of the security being traded
   */
  public Order(String id, String accountId, String ticker) {
    this.id = id;
    this.accountId = accountId;
    this.ticker = ticker;
    this.status = OrderStatus.PENDING; // just created order

  }

  /**
   * Sets whether this order buys or sells.
   *
   * @param side the order side
   * @return true if the side was set, false if the order is no longer pending
   */
  public boolean setSide(OrderSide side) {
    if (status != OrderStatus.PENDING) {
      return false;
    }
    this.side = side;
    return true;
  }

  /**
   * Sets how many units this order is for.
   *
   * @param amount the quantity, must be greater than 0
   * @return true if the amount was set, false if the order is no longer pending
   * @throws OrderException if amount is 0 or less
   */
  public boolean setAmount(long amount) throws OrderException {
    if (status != OrderStatus.PENDING) {
      return false;
    }
    if (amount <= 0) {
      throw new OrderException(OrderException.Reason.INVALID_QUANTITY, "Order " + id
          + " cannot have a quantity assigned to 0 or less.");
    }
    this.amount = amount;
    return true;
  }

  /**
   * Rejects this order, moving it from PENDING to REJECTED.
   *
   * @throws OrderException if the order isn't pending
   */
  public void rejectOrder() throws OrderException {
    if (status != OrderStatus.PENDING) {
      throw illegalTransition("reject");
    }
    this.status = OrderStatus.REJECTED;
  }

  /**
   * Fills this order, moving it from PENDING to FILLED. Partial fills are currently undefined.
   *
   * @throws OrderException if the order isn't pending, or is missing its side or amount
   */
  public void fillOrder() throws OrderException {
    if (status != OrderStatus.PENDING) {
      throw illegalTransition("fill");
    }
    if (side == null) {
      throw new OrderException(OrderException.Reason.MISSING_SIDE, "Order " + id
          + " is missing a side.");
    }
    if (amount <= 0) {
      throw new OrderException(OrderException.Reason.INVALID_QUANTITY, "Order " + id
          + " is missing an amount.");
    }
    this.status = OrderStatus.FILLED;
  }

  /**
   * Builds the exception for an order that is no longer pending.
   *
   * @param action the attempted action, used in the message
   * @return the exception to throw
   */
  private OrderException illegalTransition(String action) {
    OrderException.Reason reason = status == OrderStatus.FILLED
        ? OrderException.Reason.ALREADY_FILLED
        : OrderException.Reason.ALREADY_REJECTED;
    return new OrderException(reason, "Cannot " + action + " order " + id
        + ": status is " + status + ".");
  }

  /**
   * Returns this order's identifier.
   *
   * @return the order id
   */
  public String getId() {
    return this.id;
  }

  /**
   * Returns the id of the account that placed this order.
   *
   * @return the account id
   */
  public String getAccountId() {
    return this.accountId;
  }

  /**
   * Returns the symbol of the security being traded.
   *
   * @return the ticker
   */
  public String getTicker() {
    return this.ticker;
  }

  /**
   * Returns whether this order buys or sells.
   *
   * @return the order side, or null if it hasn't been set
   */
  public OrderSide getSide() {
    return this.side;
  }

  /**
   * Returns how many units this order is for.
   *
   * @return the amount, or 0 if it hasn't been set
   */
  public long getAmount() {
    return this.amount;
  }

  /**
   * Returns where this order is in its lifecycle.
   *
   * @return the order status
   */
  public OrderStatus getStatus() {
    return this.status;
  }
}
