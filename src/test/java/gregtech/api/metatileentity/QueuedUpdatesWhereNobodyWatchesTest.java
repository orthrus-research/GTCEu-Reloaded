package gregtech.api.metatileentity;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.Bootstrap;
import gregtech.api.util.world.DummyWorld;
import gregtech.api.util.world.LoadedWorld;
import java.util.function.Predicate;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * A machine queues what changed for the clients that have it in view. Where nobody has, the queue is let go once it
 * has grown past a few entries, since whoever comes to see the machine is sent it whole. A world that loads in cubes
 * shows a player some cubes of a column and not the others: a machine in a cube nobody watches must not go on
 * queueing because a cube above or below it is watched.
 */
class QueuedUpdatesWhereNobodyWatchesTest {

    private static final BlockPos AT = new BlockPos(3, -40, 3);

    private Scene world;
    private MetaTileEntityHolder holder;

    @BeforeAll
    static void setup() {
        Bootstrap.perform();
    }

    @BeforeEach
    void stand() {
        world = new Scene();
        LoadedWorld.setCubes(world);
        holder = new MetaTileEntityHolder();
        holder.setWorld(world);
        holder.setPos(AT);
    }

    @AfterEach
    void restore() {
        LoadedWorld.setCubes(null);
    }

    private void queue(int entries) {
        for (int i = 0; i < entries; i++) holder.writeCustomData(1000 + i, buf -> buf.writeInt(7));
    }

    @Test
    void aMachineInACubeNobodyWatchesLetsItsQueueGo() {
        world.watched = pos -> pos.getY() >= 0;

        queue(SyncedTileEntityBase.SIZE_THRESHOLD + 1);

        assertNull(holder.getUpdatePacket(), "the queue was kept for a cube nobody has in view");
        assertEquals(AT, world.asked, "the cube asked about is the machine's own");
    }

    @Test
    void aMachineInAWatchedCubeKeepsItsQueue() {
        world.watched = pos -> pos.getY() < 0;

        queue(SyncedTileEntityBase.SIZE_THRESHOLD + 1);

        assertNotNull(holder.getUpdatePacket());
    }

    @Test
    void aShortQueueIsKeptWithoutAsking() {
        world.watched = pos -> false;

        queue(SyncedTileEntityBase.SIZE_THRESHOLD);

        assertNotNull(holder.getUpdatePacket());
        assertNull(world.asked);
    }

    private static final class Scene extends DummyWorld implements LoadedWorld.Cubes {

        Predicate<BlockPos> watched = pos -> true;
        BlockPos asked;

        @Override
        public IBlockState getBlockState(BlockPos pos) {
            return Blocks.AIR.getDefaultState();
        }

        @Override
        public boolean isCubic(@NotNull World world) {
            return world == this;
        }

        @Override
        public boolean isWatched(@NotNull World world, @NotNull BlockPos pos) {
            asked = pos;
            return watched.test(pos);
        }

        @Override
        public boolean isWatchedBy(@NotNull EntityPlayerMP player, @NotNull BlockPos pos) {
            return watched.test(pos);
        }

        @Override
        public boolean loadSaved(@NotNull World world, @NotNull BlockPos pos) {
            return false;
        }

        @Override
        public boolean make(@NotNull World world, @NotNull BlockPos pos) {
            return false;
        }

        @Override
        public int minHeight(@NotNull World world) {
            return -512;
        }

        @Override
        public int maxHeight(@NotNull World world) {
            return 512;
        }
    }
}
