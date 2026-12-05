package interfaceadapter.realizedgains;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import usecase.realizedgains.RealizedGainsInputData;

/** Tests for {@link RealizedGainsController}. */
class RealizedGainsControllerTest {

  @Test
  void execute_passesTheYearOn() {
    List<RealizedGainsInputData> received = new ArrayList<>();
    RealizedGainsController controller = new RealizedGainsController(received::add);

    controller.execute(2026);
    controller.execute(null);

    assertEquals(List.of(new RealizedGainsInputData(2026), RealizedGainsInputData.ALL_TIME),
        received);
  }

  @Test
  void constructor_nullInteractor_throws() {
    assertThrows(NullPointerException.class, () -> new RealizedGainsController(null));
  }
}
