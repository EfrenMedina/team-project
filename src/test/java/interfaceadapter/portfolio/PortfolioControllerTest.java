package interfaceadapter.portfolio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

/** Tests for {@link PortfolioController}. */
class PortfolioControllerTest {

  private int calls;

  @Test
  void execute_asksTheUseCaseToLoad() {
    PortfolioController controller = new PortfolioController(() -> calls++);

    controller.execute();

    assertEquals(1, calls);
  }

  @Test
  void constructor_nullInteractor_throws() {
    assertThrows(NullPointerException.class, () -> new PortfolioController(null));
  }
}
