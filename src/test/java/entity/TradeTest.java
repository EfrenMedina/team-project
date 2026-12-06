package entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import org.junit.jupiter.api.Test;

/** Tests for {@link Trade}. */
class TradeTest {

  private static final Instant NOW = Instant.parse("2026-12-02T15:00:00Z");

  @Test
  void total_isQuantityTimesPrice() {
    // Inputs
    Trade trade = new Trade("AAPL", OrderSide.SELL, 3, Money.of("10.50"), NOW, "acc-1", "t-1");

    // Action / Assertion
    assertEquals(Money.of("31.50"), trade.total());
  }

  @Test
  void constructor_noSide_throws() {
    // Action / Assertion
    assertThrows(NullPointerException.class,
        () -> new Trade("AAPL", null, 3, Money.of("10.50"), NOW, "acc-1", "t-1"));
  }

  @Test
  void constructor_zeroPrice_throws() {
    // Action / Assertion
    assertThrows(IllegalArgumentException.class,
        () -> new Trade("AAPL", OrderSide.BUY, 3, Money.ZERO, NOW, "acc-1", "t-1"));
  }

  @Test
  void constructor_zeroQuantity_throws() {
    // Action / Assertion
    assertThrows(IllegalArgumentException.class,
        () -> new Trade("AAPL", OrderSide.BUY, 0, Money.of("10.50"), NOW, "acc-1", "t-1"));
  }
}
