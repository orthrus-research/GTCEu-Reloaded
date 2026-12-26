package gregtech.api.capability.impl.miner;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.Bootstrap;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntityHolder;
import gregtech.api.util.GTUtility;
import gregtech.api.util.world.DummyWorld;
import gregtech.api.util.world.LoadedWorld;
import gregtech.common.ConfigHolder;
import gregtech.common.metatileentities.electric.MetaTileEntityMiner;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * A miner digs down from where it stands. A world that loads in cubes is as deep as it is set up to be, and most of
 * what lies under a miner is not loaded. The miner digs as deep as it is set to and no deeper than the world goes,
 * brings in what was saved under it, and leaves what was never made unmade unless it is set to make it.
 */
class MinerInADeepWorldTest {

    private static final int EVERYTHING = 1_000_000;
    private static IBlockState ORE;

    private Scene world;
    private MinerLogic logic;
    private int oldDepth;
    private boolean oldMakes;

    @BeforeAll
    static void setup() {
        Bootstrap.perform();
        ORE = Blocks.IRON_ORE.getDefaultState();
    }

    @BeforeEach
    void keep() {
        oldDepth = ConfigHolder.machines.minerDepth;
        oldMakes = ConfigHolder.machines.minersGenerateWorld;
        world = new Scene();
    }

    @AfterEach
    void restore() {
        ConfigHolder.machines.minerDepth = oldDepth;
        ConfigHolder.machines.minersGenerateWorld = oldMakes;
        LoadedWorld.setCubes(null);
    }

    /** Stands a miner that reaches one block to each side, and has it take its place. */
    private void standMinerAt(BlockPos pos) {
        MetaTileEntityMiner miner = new MetaTileEntityMiner(GTUtility.gregtechId("deep_world_miner"), 1, 160, 1, 0);
        world.put(pos, miner);
        logic = new MinerLogic(miner, 0, 1, 1, null);
        logic.initPos(pos, 1);
    }

    @Test
    void aMinerStopsAboveTheLowestLayerOfAWorldThatIsNotCubic() {
        world.put(new BlockPos(0, 1, 0), ORE);
        world.put(new BlockPos(0, 0, 0), ORE);
        standMinerAt(new BlockPos(0, 60, 0));

        assertEquals(List.of(new BlockPos(0, 1, 0)), logic.scan(EVERYTHING));
    }

    @Test
    void aMinerDigsBelowZeroWhereTheWorldGoesDeeper() {
        world.asCubic(-64, 256);
        world.put(new BlockPos(0, -30, 0), ORE);
        world.put(new BlockPos(1, -63, 1), ORE);
        world.put(new BlockPos(0, -64, 0), ORE);
        standMinerAt(new BlockPos(0, 5, 0));

        assertEquals(List.of(new BlockPos(0, -30, 0), new BlockPos(1, -63, 1)), logic.scan(EVERYTHING));
    }

    @Test
    void aMinerDigsNoDeeperThanItIsSetTo() {
        world.asCubic(-4096, 4096);
        ConfigHolder.machines.minerDepth = 16;
        world.put(new BlockPos(0, 84, 0), ORE);
        world.put(new BlockPos(0, 83, 0), ORE);
        standMinerAt(new BlockPos(0, 100, 0));

        assertEquals(List.of(new BlockPos(0, 84, 0)), logic.scan(EVERYTHING));
        assertEquals(0, world.reads(pos -> pos.getY() < 84), "the miner looked below its depth");
    }

    @Test
    void aMinerFollowsAWorldThatWasSetUpDeeperSinceItLastLooked() {
        world.asCubic(0, 256);
        world.put(new BlockPos(0, -10, 0), ORE);
        standMinerAt(new BlockPos(0, 5, 0));
        assertEquals(List.of(), logic.scan(EVERYTHING));

        world.asCubic(-32, 256);

        assertEquals(List.of(new BlockPos(0, -10, 0)), logic.scan(EVERYTHING));
    }

    @Test
    void aMinerBringsInWhatWasSavedUnderIt() {
        world.asCubic(-64, 256);
        world.put(new BlockPos(0, -5, 0), ORE);
        world.unloaded = pos -> pos.getY() < 0;
        world.saved = pos -> true;
        standMinerAt(new BlockPos(0, 5, 0));

        assertEquals(List.of(new BlockPos(0, -5, 0)), logic.scan(EVERYTHING));
        assertEquals(0, world.made, "the miner made the world");
    }

    @Test
    void aMinerPassesOverWhatWasNeverMadeAndLeavesItUnmade() {
        world.asCubic(-64, 256);
        // the miner stands at the seam of two cubes: x of 15 and below lies in one, 16 and above in the next, and
        // its reach begins one block short of the end of the cube that was never made
        world.put(new BlockPos(14, 3, 16), ORE);
        world.put(new BlockPos(15, 2, 16), ORE);
        world.put(new BlockPos(16, 3, 16), ORE);
        world.unloaded = pos -> pos.getX() < 16;
        world.saved = pos -> false;
        standMinerAt(new BlockPos(15, 5, 16));
        // the miner itself stands in a loaded cube
        world.unloaded = pos -> pos.getX() < 16 && pos.getY() < 5;

        assertEquals(List.of(new BlockPos(16, 3, 16)), logic.scan(EVERYTHING));
        assertEquals(0, world.made, "the miner made the world");
        assertEquals(0, world.reads(world.unloaded), "the miner read a part of the world that is not loaded");
    }

    @Test
    void aMinerAsksOnceAPassAboutAPartOfTheWorldThatWasNeverMade() {
        world.asCubic(-64, 256);
        ConfigHolder.machines.minerDepth = 16;
        BlockPos ore = new BlockPos(0, -5, 0);
        world.put(ore, ORE);
        world.unloaded = pos -> pos.getY() < 0;
        world.saved = pos -> false;
        // the miner's reach crosses four columns, and below the floor of its own cube eleven layers of the four
        // cubes under it that were never made
        standMinerAt(new BlockPos(0, 5, 0));

        assertEquals(List.of(), logic.scan(EVERYTHING));
        assertEquals(4, world.asked, "the miner asked again about a part it had found it could not bring in");

        // a new pass asks again: what was never made may have been made since
        world.saved = pos -> true;
        logic.initPos(new BlockPos(0, 5, 0), 1);

        assertEquals(List.of(ore), logic.scan(EVERYTHING));
    }

    @Test
    void aMinerMakesTheWorldUnderItWhereItIsSetTo() {
        world.asCubic(-64, 256);
        ConfigHolder.machines.minersGenerateWorld = true;
        world.put(new BlockPos(0, -5, 0), ORE);
        world.unloaded = pos -> pos.getY() < 0;
        world.saved = pos -> false;
        standMinerAt(new BlockPos(0, 5, 0));

        assertEquals(List.of(new BlockPos(0, -5, 0)), logic.scan(EVERYTHING));
        assertTrue(world.made > 0);
    }

    @Test
    void anOreWhoseCubeCannotBeBroughtInStaysToBeMinedLater() {
        world.asCubic(-64, 256);
        BlockPos ore = new BlockPos(0, -5, 0);
        world.put(ore, ORE);
        standMinerAt(new BlockPos(0, 5, 0));
        logic.blocksToMine.addAll(logic.scan(EVERYTHING));
        world.unloaded = pos -> pos.getY() < 0;
        world.saved = pos -> false;
        world.reads.clear();

        assertNull(logic.nextOre(world));
        assertEquals(List.of(ore), logic.blocksToMine, "the miner let go of an ore it could not look at");
        assertEquals(0, world.reads(world.unloaded), "the miner read a part of the world that is not loaded");

        world.saved = pos -> true;

        assertEquals(ORE, logic.nextOre(world));
    }

    @Test
    void whatIsNoLongerAnOreLeavesTheList() {
        BlockPos gone = new BlockPos(0, 20, 0), still = new BlockPos(0, 10, 0);
        world.put(gone, ORE);
        world.put(still, ORE);
        standMinerAt(new BlockPos(0, 60, 0));
        logic.blocksToMine.addAll(logic.scan(EVERYTHING));
        world.put(gone, Blocks.COBBLESTONE.getDefaultState());

        assertEquals(ORE, logic.nextOre(world));
        assertEquals(List.of(still), logic.blocksToMine);
    }

    /** A world of the blocks put into it, parts of which can be unloaded, saved or never made. */
    private static final class Scene extends DummyWorld implements LoadedWorld.Cubes {

        private final Map<BlockPos, IBlockState> states = new HashMap<>();
        private final Map<BlockPos, TileEntity> tiles = new HashMap<>();
        private final Map<BlockPos, Integer> reads = new HashMap<>();
        Predicate<BlockPos> unloaded = pos -> false;
        Predicate<BlockPos> saved = pos -> false;
        int made;
        /** How often the miner asked for a part of the world that is not loaded to be brought in. */
        int asked;

        private int lowest = 0, top = 256;

        /** Makes the world one that loads in cubes and holds blocks from {@code lowest} up to below {@code top}. */
        void asCubic(int lowest, int top) {
            this.lowest = lowest;
            this.top = top;
            LoadedWorld.setCubes(this);
        }

        void put(BlockPos pos, MetaTileEntity machine) {
            MetaTileEntityHolder holder = new MetaTileEntityHolder() {

                {
                    setRawMetaTileEntity(machine);
                }
            };
            holder.setWorld(this);
            holder.setPos(pos);
            tiles.put(pos, holder);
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

        private void bringIn(BlockPos pos) {
            int x = pos.getX() >> 4, y = pos.getY() >> 4, z = pos.getZ() >> 4;
            Predicate<BlockPos> before = unloaded;
            unloaded = at -> before.test(at) && (at.getX() >> 4 != x || at.getY() >> 4 != y || at.getZ() >> 4 != z);
        }

        @Override
        public IBlockState getBlockState(BlockPos pos) {
            if (states == null) return Blocks.AIR.getDefaultState();
            reads.merge(pos, 1, Integer::sum);
            return states.getOrDefault(pos, Blocks.AIR.getDefaultState());
        }

        @Override
        public TileEntity getTileEntity(BlockPos pos) {
            reads.merge(pos, 1, Integer::sum);
            return tiles.get(pos);
        }

        @Override
        public boolean isBlockLoaded(BlockPos pos) {
            return !unloaded.test(pos);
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
            asked++;
            if (!saved.test(pos)) return false;
            bringIn(pos);
            return true;
        }

        @Override
        public boolean make(@NotNull World world, @NotNull BlockPos pos) {
            if (!saved.test(pos)) made++;
            bringIn(pos);
            return true;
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
