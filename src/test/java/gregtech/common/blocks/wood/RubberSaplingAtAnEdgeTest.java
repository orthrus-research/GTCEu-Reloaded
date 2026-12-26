package gregtech.common.blocks.wood;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.Bootstrap;
import gregtech.api.util.world.DummyWorld;
import java.util.Random;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * A rubber tree is wider and far taller than its sapling. A sapling near the edge of what is loaded must not grow:
 * the tree would be looked for and built in a part of the world that is not loaded, which loads it or makes it.
 */
class RubberSaplingAtAnEdgeTest {

    @BeforeAll
    static void setup() {
        Bootstrap.perform();
    }

    @Test
    void aSaplingWhoseTreeFitsInWhatIsLoadedMayGrow() {
        Scene world = new Scene();

        assertTrue(BlockRubberSapling.treeFitsInWhatIsLoaded(world, new BlockPos(8, 64, 8)));
        assertTrue(BlockRubberSapling.treeFitsInWhatIsLoaded(world, new BlockPos(13, 64, 13)));
    }

    @Test
    void aSaplingWhoseLeavesWouldReachIntoAnUnloadedChunkDoesNotGrow() {
        Scene world = new Scene();
        BlockRubberSapling sapling = new BlockRubberSapling();
        BlockPos pos = new BlockPos(14, 64, 8);

        assertFalse(BlockRubberSapling.treeFitsInWhatIsLoaded(world, pos));
        sapling.grow(world, new Random(1), pos, sapling.getDefaultState());

        assertEquals(0, world.reads + world.writes, "the sapling looked at or changed the world");
    }

    /** A world of which only the chunk at the origin is loaded. */
    private static final class Scene extends DummyWorld {

        int reads, writes;

        @Override
        protected boolean isChunkLoaded(int x, int z, boolean allowEmpty) {
            return x == 0 && z == 0;
        }

        @Override
        public IBlockState getBlockState(BlockPos pos) {
            reads++;
            return Blocks.AIR.getDefaultState();
        }

        @Override
        public boolean setBlockState(BlockPos pos, IBlockState state, int flags) {
            writes++;
            return true;
        }
    }
}
