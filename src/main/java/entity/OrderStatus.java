package entity;

/** Where an {@link Order} is in its lifecycle. */
public enum OrderStatus {
  /** Created but not yet sent; its side and amount can still be changed. */
  PENDING,
  /** Executed in full. */
  FILLED,
  /** Refused, for example for lack of cash or shares. */
  REJECTED
}
