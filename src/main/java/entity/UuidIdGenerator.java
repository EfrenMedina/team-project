package entity;

import java.util.UUID;

/** Gives out random UUIDs as ids, which in practice never repeat. */
public class UuidIdGenerator implements IdGenerator {

  @Override
  public String nextId() {
    return UUID.randomUUID().toString();
  }
}
