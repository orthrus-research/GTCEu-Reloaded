package gregtech.api.worldgen.shape;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class SingleBlockGeneratorTest {

    @Test
    public void Test_Walk_Leaves_The_Origin() {
        JsonArray range = new JsonArray();
        range.add(8);
        range.add(8);
        JsonObject config = new JsonObject();
        config.add("blocks_count", range);
        SingleBlockGenerator generator = new SingleBlockGenerator();
        generator.loadFromConfig(config);

        Set<List<Integer>> positions = new HashSet<>();
        generator.generate(new Random(7), (x, y, z, withRandom) -> positions.add(List.of(x, y, z)));

        // a random walk that never steps back places its blocks at more than one position
        assertTrue(positions.size() > 1);
    }

    @Test
    public void Test_Walk_Never_Revisits_The_Previous_Block() {
        JsonArray range = new JsonArray();
        range.add(3);
        range.add(3);
        JsonObject config = new JsonObject();
        config.add("blocks_count", range);
        SingleBlockGenerator generator = new SingleBlockGenerator();
        generator.loadFromConfig(config);

        // three steps where none undoes the one before always place three distinct blocks
        for (int seed = 0; seed < 200; seed++) {
            Set<List<Integer>> positions = new HashSet<>();
            generator.generate(new Random(seed), (x, y, z, withRandom) -> positions.add(List.of(x, y, z)));
            assertEquals(3, positions.size(), "seed " + seed);
        }
    }
}
