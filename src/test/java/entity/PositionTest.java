package entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PositionTest {

  // Constructor

  @Test
  void constructor_storesSharesAndCost() {
    // Inputs
    Position pos = new Position("AAPL", 10, Money.of("1000.00"));

    // Assertion
    assertEquals("AAPL", pos.getTicker());
    assertEquals(10L, pos.getQuantity());
    assertEquals(Money.of("1000.00"), pos.getTotalCost());
    assertEquals(Money.of("100.00"), pos.getAverageCost());
  }

  @Test
  void constructor_zeroQuantity_throws() {
    assertThrows(IllegalArgumentException.class,
        () -> new Position("AAPL", 0, Money.of("1000.00")));
  }

  @Test
  void constructor_zeroCost_throws() {
    assertThrows(IllegalArgumentException.class, () -> new Position("AAPL", 10, Money.ZERO));
  }

  // addShares

  @Test
  void addShares_blendsAverageCost() {
    // Inputs
    Position pos = new Position("AAPL", 10, Money.of("1000.00"));

    // Action
    pos.addShares(10, Money.of("1200.00"));

    // Assertion
    assertEquals(20L, pos.getQuantity());
    assertEquals(Money.of("2200.00"), pos.getTotalCost());
    assertEquals(Money.of("110.00"), pos.getAverageCost());
  }

  // removeShares

  @Test
  void removeShares_reducesCostInProportion() {
    // Inputs
    Position pos = new Position("AAPL", 20, Money.of("2200.00"));

    // Action
    pos.removeShares(5);

    // Assertion
    assertEquals(15L, pos.getQuantity());
    assertEquals(Money.of("1650.00"), pos.getTotalCost());
    assertEquals(Money.of("110.00"), pos.getAverageCost());
  }

  @Test
  void buyTenAt100_buyTenAt120_sellFive_costBase1650_averageCost110() {
    // Inputs: the SCRUM-38 example, step by step
    Position pos = new Position("AAPL", 10, Money.of("1000.00"));
    pos.addShares(10, Money.of("1200.00"));

    // Action
    Money costRemoved = pos.removeShares(5);

    // Assertion
    assertEquals(15L, pos.getQuantity());
    assertEquals(Money.of("550.00"), costRemoved);
    assertEquals(Money.of("1650.00"), pos.getTotalCost());
    assertEquals(Money.of("110.00"), pos.getAverageCost());
  }

  @Test
  void removeShares_all_leavesEmptyPositionWithNoCost() {
    // Inputs
    Position pos = new Position("AAPL", 10, Money.of("1000.00"));

    // Action
    pos.removeShares(10);

    // Assertion
    assertTrue(pos.isEmpty());
    assertEquals(Money.ZERO, pos.getTotalCost());
    assertEquals(Money.ZERO, pos.getAverageCost());
  }

  @Test
  void removeShares_moreThanHeld_throws() {
    // Inputs
    Position pos = new Position("AAPL", 10, Money.of("1000.00"));

    // Action and assertion
    assertThrows(IllegalArgumentException.class, () -> pos.removeShares(11));
    assertEquals(10L, pos.getQuantity());
  }

  @Test
  void removeShares_zero_throws() {
    // Inputs
    Position pos = new Position("AAPL", 10, Money.of("1000.00"));

    // Action and assertion
    assertThrows(IllegalArgumentException.class, () -> pos.removeShares(0));
  }

  // removeShares returns the cost removed (SCRUM-34)

  @Test
  void removeShares_part_returnsTheCostOfTheSharesSold() {
    // Inputs: docs/ledger.md, 10 AAPL that cost $1,500
    Position pos = new Position("AAPL", 10, Money.of("1500.00"));

    // Action
    Money removed = pos.removeShares(5);

    // Assertion
    assertEquals(Money.of("750.00"), removed);
    assertEquals(Money.of("750.00"), pos.getTotalCost());
  }

  @Test
  void removeShares_all_returnsTheWholeCost() {
    // Inputs
    Position pos = new Position("AAPL", 3, Money.of("100.00"));

    // Action
    Money removed = pos.removeShares(3);

    // Assertion
    assertEquals(Money.of("100.00"), removed);
  }

  @Test
  void removeShares_severalSales_removedCostsAddUpToTheTotalCost() {
    // Inputs: $100 over 3 shares doesn't divide evenly
    Position pos = new Position("AAPL", 3, Money.of("100.00"));

    // Action
    Money first = pos.removeShares(1);
    Money second = pos.removeShares(1);
    Money third = pos.removeShares(1);

    // Assertion: rounding never loses or invents a cent
    assertEquals(Money.of("100.00"), first.add(second).add(third));
    assertTrue(pos.isEmpty());
  }

  // removeSharesAtCost (review fix: the cost is worked out once)

  @Test
  void removeSharesAtCost_part_takesOffExactlyThatCost() {
    // Inputs: 15 shares; the sale's cost was worked out when 10 were held
    Position pos = new Position("AAPL", 15, Money.of("2500.00"));

    // Action
    pos.removeSharesAtCost(5, Money.of("750.00"));

    // Assertion
    assertEquals(10L, pos.getQuantity());
    assertEquals(Money.of("1750.00"), pos.getTotalCost());
  }

  @Test
  void removeSharesAtCost_all_needsTheWholeCost() {
    // Inputs
    Position pos = new Position("AAPL", 5, Money.of("750.00"));

    // Action
    pos.removeSharesAtCost(5, Money.of("750.00"));

    // Assertion
    assertTrue(pos.isEmpty());
    assertEquals(Money.ZERO, pos.getTotalCost());
  }

  @Test
  void removeSharesAtCost_costDoesNotFit_throwsAndChangesNothing() {
    // Inputs
    Position pos = new Position("AAPL", 10, Money.of("1000.00"));

    // Action and assertion: all shares but not all the cost; cost left at zero with shares
    // left; more than the total; negative; too many shares; no shares
    assertThrows(IllegalArgumentException.class,
        () -> pos.removeSharesAtCost(10, Money.of("999.99")));
    assertThrows(IllegalArgumentException.class,
        () -> pos.removeSharesAtCost(5, Money.of("1000.00")));
    assertThrows(IllegalArgumentException.class,
        () -> pos.removeSharesAtCost(5, Money.of("1000.01")));
    assertThrows(IllegalArgumentException.class,
        () -> pos.removeSharesAtCost(5, Money.of("-1.00")));
    assertThrows(IllegalArgumentException.class,
        () -> pos.removeSharesAtCost(11, Money.of("100.00")));
    assertThrows(IllegalArgumentException.class,
        () -> pos.removeSharesAtCost(0, Money.ZERO));
    assertEquals(10L, pos.getQuantity());
    assertEquals(Money.of("1000.00"), pos.getTotalCost());
  }
}
