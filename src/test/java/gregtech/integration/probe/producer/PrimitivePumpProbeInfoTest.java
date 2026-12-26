package gregtech.integration.probe.producer;

import static org.junit.jupiter.api.Assertions.assertEquals;

import gregtech.integration.probe.PlainProbeRenderer;
import gregtech.integration.probe.ProbeLine;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

public class PrimitivePumpProbeInfoTest {

    @Test
    public void showsProductionPerSecond() {
        List<ProbeLine> lines = new ArrayList<>();
        PrimitivePumpProbeInfo.addLines(350, lines);

        assertEquals(
                List.of("<info>[gregtech.top.primitive_pump_production] &b350&r L/s"),
                PlainProbeRenderer.render(lines));
    }
}
