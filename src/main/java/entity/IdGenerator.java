package entity;

/** Gives out unique ids for new records, such as orders, trades and journal entries. */
public interface IdGenerator {

  /**
   * Returns a new id, different from every id given out before.
   *
   * @return the id
   */
  String nextId();
}
