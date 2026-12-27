package gregtech.api.pattern;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.Bootstrap;
import gregtech.api.util.RelativeDirection;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * What a layer that was tried and did not match leaves behind. Each layer is two blocks, read in the order a layer
 * is written here, and the layers go up from the controller at the origin.
 */
class RepeatedAisleTest {

    private static final String SEEN = "seen";

    private final DualPatternTestWorld world = new DualPatternTestWorld();

    @BeforeAll
    static void setup() {
        Bootstrap.perform();
    }

    @Test
    void aBlockOfTheNextLayerIsCountedOnceTowardsALimit() {
        for (int height = 1; height <= 5; height++) {
            BlockPattern pattern = tower(is(Blocks.GOLD_BLOCK).setMaxGlobalLimited(1));
            buildTower(height);
            layer(height + 1, Blocks.GOLD_BLOCK, Blocks.STONE);
            assertNotNull(check(pattern), "height " + height);
            assertEquals(height, pattern.formedRepetitionCount[1]);

            layer(1, Blocks.GOLD_BLOCK, Blocks.DIRT);
            assertNull(check(pattern), "two of one, height " + height);
        }
    }

    @Test
    void aBlockOfTheNextLayerIsCountedOnceTowardsAMinimum() {
        for (int height = 1; height <= 5; height++) {
            BlockPattern pattern = tower(is(Blocks.GOLD_BLOCK).setMinGlobalLimited(2));
            buildTower(height);
            layer(height + 1, Blocks.GOLD_BLOCK, Blocks.STONE);
            assertNull(check(pattern), "one of two, height " + height);

            layer(1, Blocks.GOLD_BLOCK, Blocks.DIRT);
            assertNotNull(check(pattern), "height " + height);
        }
    }

    @Test
    void theMatchContextHoldsOnlyWhatTheMatchedLayersWrote() {
        BlockPattern pattern = start().aisle("S", "C")
                .aisleRepeatable(1, 5, "P", "D")
                .aisle(" ", "C")
                .where('P', recordingGold())
                .build();
        layer(0, Blocks.DIAMOND_BLOCK, Blocks.STONE);
        layer(1, Blocks.GOLD_BLOCK, Blocks.DIRT);
        layer(2, Blocks.GOLD_BLOCK, Blocks.DIRT);
        layer(3, Blocks.GOLD_BLOCK, Blocks.STONE);

        PatternMatchContext context = check(pattern);
        assertNotNull(context);
        assertEquals(List.of(new BlockPos(0, 1, 0), new BlockPos(0, 2, 0)), context.get(SEEN));
    }

    @Test
    void aStartThatIsGivenUpLeavesNoCountsAndNoLayers() {
        BlockPattern pattern = start().aisleRepeatable(1, 3, "G", "D")
                .aisleRepeatable(2, 2, "C", "C")
                .aisle("S", "C")
                .where('G', is(Blocks.GOLD_BLOCK).setMaxGlobalLimited(1))
                .build();
        // the start of another one below, with one layer of the second aisle where it needs two
        layer(-5, Blocks.GOLD_BLOCK, Blocks.DIRT);
        layer(-4, Blocks.STONE, Blocks.STONE);
        layer(-3, Blocks.GOLD_BLOCK, Blocks.DIRT);
        layer(-2, Blocks.STONE, Blocks.STONE);
        layer(-1, Blocks.STONE, Blocks.STONE);
        layer(0, Blocks.DIAMOND_BLOCK, Blocks.STONE);

        assertNotNull(check(pattern));
        assertArrayEquals(new int[] {1, 2, 1}, pattern.formedRepetitionCount);
    }

    @Test
    void theMinimumOfALayerThatMayBeLeftOutIsStillAskedFor() {
        BlockPattern pattern = start().aisle("S", "C")
                .aisleRepeatable(0, 3, "G", "D")
                .aisle("C", "C")
                .where('G', is(Blocks.GOLD_BLOCK).setMinGlobalLimited(1))
                .build();
        layer(0, Blocks.DIAMOND_BLOCK, Blocks.STONE);
        layer(1, Blocks.STONE, Blocks.STONE);
        assertNull(check(pattern));
    }

    @Test
    void aStructureGrowsWhenTheLayerThatDidNotMatchDoes() {
        BlockPattern pattern = start().aisle("S", "C")
                .aisleRepeatable(1, 5, "P", "C")
                .aisle(" ", "C")
                .where('P', recordingGold())
                .build();
        layer(0, Blocks.DIAMOND_BLOCK, Blocks.STONE);
        layer(1, Blocks.GOLD_BLOCK, Blocks.STONE);
        layer(2, Blocks.AIR, Blocks.STONE);
        layer(3, Blocks.AIR, Blocks.STONE);
        assertNotNull(checkAgain(pattern));
        assertEquals(1, pattern.formedRepetitionCount[1]);

        // only the layer that was tried and did not match has read this place
        layer(2, Blocks.GOLD_BLOCK, Blocks.STONE);
        assertNotNull(checkAgain(pattern));
        assertEquals(2, pattern.formedRepetitionCount[1]);
    }

    @Test
    void aStartThatFailsTakesNoLayerFromTheFirstAisle() {
        for (int dirt = 1; dirt <= 3; dirt++) {
            BlockPattern pattern = start().aisleRepeatable(1, 3, "G", "C")
                    .aisleRepeatable(1, 3, "D", "C")
                    .aisle("S", "C")
                    .where('G', is(Blocks.GOLD_BLOCK).setMinGlobalLimited(3))
                    .build();
            for (int y = -7; y < 0; y++) layer(y, Blocks.AIR, Blocks.AIR);
            for (int i = 1; i <= dirt; i++) layer(-i, Blocks.DIRT, Blocks.STONE);
            for (int i = 1; i <= 3; i++) layer(-dirt - i, Blocks.GOLD_BLOCK, Blocks.STONE);
            layer(0, Blocks.DIAMOND_BLOCK, Blocks.STONE);

            assertNotNull(check(pattern), dirt + " dirt");
            assertArrayEquals(new int[] {3, dirt, 1}, pattern.formedRepetitionCount);
        }
    }

    @Test
    void theFirstAisleBelowItsMinimumIsRefused() {
        BlockPattern pattern = start().aisleRepeatable(3, 5, "D", "C")
                .aisleRepeatable(1, 3, "C", "C")
                .aisle("S", "C")
                .build();
        layer(0, Blocks.DIAMOND_BLOCK, Blocks.STONE);
        for (int y = -3; y < 0; y++) layer(y, Blocks.STONE, Blocks.STONE);
        for (int layers = 1; layers <= 5; layers++) {
            layer(-3 - layers, Blocks.DIRT, Blocks.STONE);
            assertEquals(layers >= 3, check(pattern) != null, layers + " layers");
            if (layers >= 3) assertArrayEquals(new int[] {layers, 3, 1}, pattern.formedRepetitionCount);
        }
    }

    @Test
    void optionalAislesDoNotStandInForAFirstAisleThatDoesNotMatch() {
        BlockPattern pattern =
                start().aisle("S", "D").aisleRepeatable(0, 2, "C", "D").build();
        layer(0, Blocks.DIAMOND_BLOCK, Blocks.STONE);
        assertNull(check(pattern));
        assertNotNull(pattern.getError());

        layer(0, Blocks.DIAMOND_BLOCK, Blocks.DIRT);
        assertNotNull(check(pattern));
        assertArrayEquals(new int[] {1, 0}, pattern.formedRepetitionCount);
    }

    @Test
    void theFirstAisleLeavesTheLayersThatTheNextOnesNeed() {
        // the first aisle matches the layer of the controller too
        BlockPattern pattern =
                start().aisleRepeatable(1, 3, " ", "C").aisle("S", "C").build();
        layer(-2, Blocks.STONE, Blocks.STONE);
        layer(-1, Blocks.STONE, Blocks.STONE);
        layer(0, Blocks.DIAMOND_BLOCK, Blocks.STONE);
        assertNotNull(check(pattern));
        assertArrayEquals(new int[] {2, 1}, pattern.formedRepetitionCount);

        // and here the second layer of gold, of which the next aisle needs one
        pattern = start().aisleRepeatable(1, 3, "G", "C")
                .aisle("G", "C")
                .aisleRepeatable(1, 3, "D", "C")
                .aisle("S", "C")
                .where('G', is(Blocks.GOLD_BLOCK))
                .build();
        layer(-5, Blocks.AIR, Blocks.AIR);
        layer(-4, Blocks.GOLD_BLOCK, Blocks.STONE);
        layer(-3, Blocks.GOLD_BLOCK, Blocks.STONE);
        layer(-2, Blocks.DIRT, Blocks.STONE);
        layer(-1, Blocks.DIRT, Blocks.STONE);
        assertNotNull(check(pattern));
        assertArrayEquals(new int[] {1, 1, 2, 1}, pattern.formedRepetitionCount);
    }

    @Test
    void aMissedMinimumIsTheErrorOfASearchThatFails() {
        BlockPattern pattern = start().aisleRepeatable(1, 3, "G", "C")
                .aisle("S", "C")
                .where('G', is(Blocks.GOLD_BLOCK).setMinGlobalLimited(3))
                .build();
        layer(-2, Blocks.GOLD_BLOCK, Blocks.STONE);
        layer(-1, Blocks.GOLD_BLOCK, Blocks.STONE);
        layer(0, Blocks.DIAMOND_BLOCK, Blocks.STONE);
        assertNull(check(pattern));
        TraceabilityPredicate.SinglePredicateError error =
                assertInstanceOf(TraceabilityPredicate.SinglePredicateError.class, pattern.getError());
        assertEquals(1, error.type);
    }

    private static FactoryBlockPattern start() {
        return FactoryBlockPattern.start(RelativeDirection.RIGHT, RelativeDirection.FRONT, RelativeDirection.UP)
                .where('S', is(Blocks.DIAMOND_BLOCK).setCenter())
                .where('C', is(Blocks.STONE))
                .where('D', is(Blocks.DIRT));
    }

    private static BlockPattern tower(TraceabilityPredicate limited) {
        return start().aisle("S", "C")
                .aisleRepeatable(1, 5, "X", "D")
                .aisle("X", "C")
                .where('X', limited.or(is(Blocks.STONE)))
                .build();
    }

    private static TraceabilityPredicate is(Block block) {
        IBlockState wanted = block.getDefaultState();
        return new TraceabilityPredicate(state -> state.getBlockState() == wanted);
    }

    /** Adds each gold block to a list it keeps in the match context, and changes that list as it goes. */
    private static TraceabilityPredicate recordingGold() {
        return new TraceabilityPredicate(state -> {
            if (state.getBlockState().getBlock() != Blocks.GOLD_BLOCK) return false;
            List<BlockPos> seen = state.getMatchContext().getOrPut(SEEN, new ArrayList<>());
            seen.add(state.getPos());
            return true;
        });
    }

    private void buildTower(int height) {
        layer(0, Blocks.DIAMOND_BLOCK, Blocks.STONE);
        for (int y = 1; y <= height; y++) layer(y, Blocks.STONE, Blocks.DIRT);
    }

    private void layer(int y, Block first, Block second) {
        world.put(new BlockPos(0, y, 0), first.getDefaultState());
        world.put(new BlockPos(0, y, 1), second.getDefaultState());
    }

    private PatternMatchContext check(BlockPattern pattern) {
        pattern.clearCache();
        return checkAgain(pattern);
    }

    private PatternMatchContext checkAgain(BlockPattern pattern) {
        return pattern.checkPatternFastAt(world, BlockPos.ORIGIN, EnumFacing.SOUTH, EnumFacing.NORTH, false);
    }
}
