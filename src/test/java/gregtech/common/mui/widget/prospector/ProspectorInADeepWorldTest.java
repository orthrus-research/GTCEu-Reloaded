package gregtech.common.mui.widget.prospector;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.Bootstrap;
import gregtech.api.util.world.DummyWorld;
import gregtech.api.util.world.LoadedWorld;
import gregtech.common.ConfigHolder;
import gregtech.core.network.packets.PacketProspecting;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.IChunkProvider;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * A prospector looks through the chunks around its holder for ores. A world that loads in cubes holds blocks below
 * zero and far above the old top, and has loaded only the cubes near a player: the prospector looks at those, as
 * far up and down as it is set to, and reads nothing of a cube that is not loaded.
 */
class ProspectorInADeepWorldTest {

    private static IBlockState ORE;

    private Scene world;
    private PacketProspecting packet;
    private int oldDepth;

    @BeforeAll
    static void setup() {
        Bootstrap.perform();
        ORE = Blocks.IRON_ORE.getDefaultState();
    }

    @BeforeEach
    void keep() {
        oldDepth = ConfigHolder.tools.prospectorDepth;
        world = new Scene();
        packet = new PacketProspecting(0, 0, 0, 0, 0, 0, ProspectorMode.ORE);
    }

    @AfterEach
    void restore() {
        ConfigHolder.tools.prospectorDepth = oldDepth;
        LoadedWorld.setCubes(null);
    }

    private boolean scanFrom(int height) {
        return ProspectingSyncHandler.scanOres(world, 0, 0, height, new IdentityHashMap<>(), packet);
    }

    private Map<BlockPos, String> found() {
        Map<BlockPos, String> found = new HashMap<>();
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                if (packet.map[x][z] == null) continue;
                for (var entry : packet.map[x][z].int2ObjectEntrySet()) {
                    found.put(new BlockPos(x, entry.getIntKey(), z), entry.getValue());
                }
            }
        }
        return found;
    }

    @Test
    void aWorldThatIsNotCubicIsLookedThroughFromAboveItsLowestLayerToItsSurface() {
        world.put(new BlockPos(2, 0, 2), ORE);
        world.put(new BlockPos(2, 1, 2), ORE);
        world.put(new BlockPos(3, 70, 4), ORE);

        assertTrue(scanFrom(64));
        assertEquals(Map.of(new BlockPos(2, 1, 2), "oreIron", new BlockPos(3, 70, 4), "oreIron"), found());
    }

    @Test
    void oresBelowZeroAndAboveTheOldTopAreFound() {
        world.asCubic(-512, 1024);
        world.put(new BlockPos(1, -100, 1), ORE);
        world.put(new BlockPos(1, 300, 1), ORE);
        world.put(new BlockPos(5, 60, 5), ORE);

        assertTrue(scanFrom(64));
        assertEquals(
                Map.of(
                        new BlockPos(1, -100, 1), "oreIron",
                        new BlockPos(1, 300, 1), "oreIron",
                        new BlockPos(5, 60, 5), "oreIron"),
                found());
    }

    @Test
    void theLowestLayerOfADeepWorldIsLeftOut() {
        world.asCubic(-64, 256);
        world.put(new BlockPos(1, -64, 1), ORE);
        world.put(new BlockPos(1, -63, 1), ORE);

        assertTrue(scanFrom(0));
        assertEquals(Map.of(new BlockPos(1, -63, 1), "oreIron"), found());
    }

    @Test
    void aProspectorLooksNoFurtherUpOrDownThanItIsSetTo() {
        world.asCubic(-4096, 4096);
        ConfigHolder.tools.prospectorDepth = 20;
        world.put(new BlockPos(0, 121, 0), ORE);
        world.put(new BlockPos(0, 120, 0), ORE);
        world.put(new BlockPos(0, 80, 0), ORE);
        world.put(new BlockPos(0, 79, 0), ORE);

        assertTrue(scanFrom(100));
        assertEquals(Map.of(new BlockPos(0, 120, 0), "oreIron", new BlockPos(0, 80, 0), "oreIron"), found());
        assertEquals(0, world.reads(pos -> pos.getY() < 80 || pos.getY() > 120), "the prospector looked too far");
    }

    @Test
    void aCubeThatIsNotLoadedIsNotRead() {
        world.asCubic(-512, 512);
        world.put(new BlockPos(1, -20, 1), ORE);
        world.put(new BlockPos(1, 20, 1), ORE);
        world.unloaded = pos -> pos.getY() < 0;

        assertTrue(scanFrom(10));
        assertEquals(Map.of(new BlockPos(1, 20, 1), "oreIron"), found());
        assertEquals(0, world.reads(world.unloaded), "the prospector read a cube that is not loaded");
    }

    @Test
    void aChunkWithNoCubeLoadedInReachIsNotKnownToBeEmpty() {
        world.asCubic(-512, 512);
        ConfigHolder.tools.prospectorDepth = 32;
        world.put(new BlockPos(1, 20, 1), ORE);
        world.unloaded = pos -> pos.getY() < 100;

        assertFalse(scanFrom(10));
        assertEquals(Map.of(), found());
        assertEquals(0, world.reads(pos -> true));
    }

    @Test
    void aChunkThatIsNotLoadedIsNotLookedAt() {
        world.put(new BlockPos(1, 20, 1), ORE);
        world.columnLoaded = false;

        assertFalse(scanFrom(10));
        assertEquals(0, world.reads(pos -> true));
        assertEquals(0, world.columnsBroughtIn, "the prospector brought in a chunk");
    }

    @Test
    void nothingAboveTheHighestBlockOfAColumnIsRead() {
        world.asCubic(-512, 512);
        world.put(new BlockPos(1, 20, 1), ORE);

        assertTrue(scanFrom(10));
        assertEquals(0, world.reads(pos -> pos.getY() > 20));
    }

    /** One chunk of the blocks put into it, cubes of which can be unloaded. */
    private static final class Scene extends DummyWorld implements LoadedWorld.Cubes {

        private final Map<BlockPos, IBlockState> states = new HashMap<>();
        private final Map<BlockPos, Integer> reads = new HashMap<>();
        Predicate<BlockPos> unloaded = pos -> false;
        boolean columnLoaded = true;
        int columnsBroughtIn;
        private int lowest = 0, top = 256;
        private Chunk column;

        void asCubic(int lowest, int top) {
            this.lowest = lowest;
            this.top = top;
            LoadedWorld.setCubes(this);
        }

        void put(BlockPos pos, IBlockState state) {
            states.put(pos, state);
        }

        int reads(Predicate<BlockPos> where) {
            return reads.entrySet().stream()
                    .filter(read -> where.test(read.getKey()))
                    .mapToInt(Map.Entry::getValue)
                    .sum();
        }

        private Chunk column() {
            if (column == null) {
                column = new Chunk(this, 0, 0) {

                    @Override
                    public IBlockState getBlockState(int x, int y, int z) {
                        BlockPos pos = new BlockPos(x, y, z);
                        reads.merge(pos, 1, Integer::sum);
                        return states.getOrDefault(pos, Blocks.AIR.getDefaultState());
                    }

                    @Override
                    public int getHeightValue(int x, int z) {
                        return states.keySet().stream()
                                .filter(pos -> pos.getX() == x && pos.getZ() == z)
                                .mapToInt(pos -> pos.getY() + 1)
                                .max()
                                .orElse(lowest);
                    }
                };
            }
            return column;
        }

        @NotNull
        @Override
        protected IChunkProvider createChunkProvider() {
            return new IChunkProvider() {

                @Override
                public @Nullable Chunk getLoadedChunk(int x, int z) {
                    return columnLoaded && x == 0 && z == 0 ? column() : null;
                }

                @Override
                public @NotNull Chunk provideChunk(int x, int z) {
                    columnsBroughtIn++;
                    return column();
                }

                @Override
                public boolean tick() {
                    return false;
                }

                @Override
                public @NotNull String makeString() {
                    return "Scene";
                }

                @Override
                public boolean isChunkGeneratedAt(int x, int z) {
                    return true;
                }
            };
        }

        @Override
        public boolean isBlockLoaded(BlockPos pos) {
            return columnLoaded && !unloaded.test(pos);
        }

        @Override
        public boolean isOutsideBuildHeight(BlockPos pos) {
            return pos.getY() < lowest || pos.getY() >= top;
        }

        @Override
        public boolean isCubic(@NotNull World world) {
            return world == this;
        }

        @Override
        public boolean loadSaved(@NotNull World world, @NotNull BlockPos pos) {
            throw new AssertionError("a prospector loads nothing");
        }

        @Override
        public boolean make(@NotNull World world, @NotNull BlockPos pos) {
            throw new AssertionError("a prospector makes nothing");
        }

        @Override
        public boolean isWatched(@NotNull World world, @NotNull BlockPos pos) {
            return true;
        }

        @Override
        public boolean isWatchedBy(@NotNull EntityPlayerMP player, @NotNull BlockPos pos) {
            return true;
        }

        @Override
        public int minHeight(@NotNull World world) {
            return lowest;
        }

        @Override
        public int maxHeight(@NotNull World world) {
            return top;
        }
    }
}
