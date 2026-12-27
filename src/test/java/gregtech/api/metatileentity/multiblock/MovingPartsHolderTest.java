package gregtech.api.metatileentity.multiblock;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.Bootstrap;
import gregtech.api.metatileentity.MetaTileEntityHolder;
import gregtech.api.util.GTUtility;
import gregtech.api.util.world.DummySaveHandler;
import gregtech.client.renderer.handler.MetaTileEntityTESR;
import gregtech.common.metatileentities.multi.electric.MetaTileEntityElectricBlastFurnace;
import java.lang.reflect.Field;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.profiler.Profiler;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameType;
import net.minecraft.world.World;
import net.minecraft.world.WorldProviderSurface;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraft.world.storage.WorldInfo;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** What a machine's tile says of how it is drawn, with and without moving parts. */
class MovingPartsHolderTest {

    private static final BlockPos AT = new BlockPos(3, 64, -5);

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
    }

    @Test
    void aMachineWithoutMovingPartsKeepsItsBoxDistanceAndGlobalFlag() throws ReflectiveOperationException {
        MetaTileEntityElectricBlastFurnace furnace = furnace();
        MetaTileEntityHolder holder = holder(furnace);

        assertNull(holder.movingParts());
        assertEquals(new AxisAlignedBB(AT), holder.getRenderBoundingBox());
        assertEquals(4096, holder.getMaxRenderDistanceSquared());
        assertFalse(new MetaTileEntityTESR().isGlobalRenderer(holder));

        // as does one whose model has nothing that moves now
        give(furnace, new Parts(null));
        assertEquals(new AxisAlignedBB(AT), holder.getRenderBoundingBox());
        assertEquals(4096, holder.getMaxRenderDistanceSquared());
        assertFalse(new MetaTileEntityTESR().isGlobalRenderer(holder));
    }

    @Test
    void theBoxOfAMachineWithMovingPartsIsTheirsAsItIsNow() throws ReflectiveOperationException {
        MetaTileEntityElectricBlastFurnace furnace = furnace();
        MetaTileEntityHolder holder = holder(furnace);
        Parts parts = new Parts(new AxisAlignedBB(AT).grow(2));
        give(furnace, parts);

        assertSame(parts.box, holder.getRenderBoundingBox(), "nothing is made for asking");
        parts.box = new AxisAlignedBB(AT).grow(3);
        assertSame(parts.box, holder.getRenderBoundingBox());
    }

    private static MetaTileEntityElectricBlastFurnace furnace() {
        return new MetaTileEntityElectricBlastFurnace(GTUtility.gregtechId("moving_ebf"));
    }

    /** A tile of a client's world. */
    private static MetaTileEntityHolder holder(MultiblockControllerBase machine) {
        MetaTileEntityHolder holder = new MetaTileEntityHolder() {

            {
                setRawMetaTileEntity(machine);
            }
        };
        holder.setWorld(new ClientWorld());
        holder.setPos(AT);
        return holder;
    }

    private static void give(MultiblockControllerBase machine, MultimeshMovingParts parts)
            throws ReflectiveOperationException {
        Field field = MultiblockControllerBase.class.getDeclaredField("movingParts");
        field.setAccessible(true);
        field.set(machine, parts);
    }

    /** A client's world, of which nothing is asked but that it is one. */
    private static final class ClientWorld extends World {

        ClientWorld() {
            super(
                    new DummySaveHandler(),
                    new WorldInfo(
                            new WorldSettings(1L, GameType.SURVIVAL, true, false, WorldType.DEFAULT), "DummyClient"),
                    new WorldProviderSurface(),
                    new Profiler(),
                    true);
            provider.setWorld(this);
        }

        @Override
        protected IChunkProvider createChunkProvider() {
            return null;
        }

        @Override
        protected boolean isChunkLoaded(int x, int z, boolean allowEmpty) {
            return true;
        }
    }

    /** Moving parts in a box, or none that move for no box. */
    private static final class Parts implements MultimeshMovingParts {

        AxisAlignedBB box;

        Parts(AxisAlignedBB box) {
            this.box = box;
        }

        @Override
        public void tick() {}

        @Override
        public boolean moves() {
            return box != null;
        }

        @Override
        public boolean draws(int pass) {
            return false;
        }

        @Override
        public AxisAlignedBB box() {
            return box;
        }

        @Override
        public boolean global() {
            return box != null;
        }

        @Override
        public double viewDistanceSquared() {
            return 16384;
        }

        @Override
        public void render(
                BufferBuilder buffer, double x, double y, double z, float partialTicks, int pass, boolean direct) {}
    }
}
