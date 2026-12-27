package gregtech.client.renderer.look;

import static org.junit.jupiter.api.Assertions.*;

import com.example.gtaddon.multimesh.FixtureDrumMachine;
import gregtech.Bootstrap;
import net.minecraft.util.ResourceLocation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Each machine's model and pattern describe the same blocks. */
class MultimeshPatternTest {

    private static final ResourceLocation ID = new ResourceLocation("gregtech", "test_drum");

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
    }

    @Test
    void theDrum() {
        MultimeshPatterns.assertMatches(new FixtureDrumMachine(ID), MultimeshSamples.bytes("accepted/drum.json"));
    }

    @Test
    void aModelOfOtherBlocksDoesNotPass() {
        assertThrows(
                AssertionError.class,
                () -> MultimeshPatterns.assertMatches(
                        new FixtureDrumMachine(ID), MultimeshSamples.bytes("accepted/casing.json")));
    }
}
