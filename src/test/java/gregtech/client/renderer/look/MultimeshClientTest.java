package gregtech.client.renderer.look;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.GameStateExtension;
import gregtech.api.GTValues;
import gregtech.api.block.machines.BlockMachine;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntityHolder;
import gregtech.api.metatileentity.multiblock.StructureTestWorld;
import gregtech.api.metatileentity.multiblock.TestMultiblock;
import gregtech.api.util.GTUtility;
import gregtech.common.metatileentities.multi.multiblockpart.MetaTileEntityItemBus;
import java.nio.file.Path;
import net.minecraft.init.Blocks;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

/** What a client makes of a machine block, before and after it has been told which machine it is. */
@ExtendWith(GameStateExtension.class)
class MultimeshClientTest {

    private static final BlockPos AT = new BlockPos(5, 64, 5);

    @TempDir
    Path directory;

    private StructureTestWorld world;

    @BeforeEach
    void open() {
        world = new StructureTestWorld(directory);
    }

    @Test
    void aHatchIsOnItsWayAndThenAPart() {
        world.put(AT, new BlockMachine().getDefaultState());
        assertTrue(MultimeshClient.isArriving(world, AT), "no tile entity yet");
        assertFalse(MultimeshClient.isPart(world, AT));

        world.setTileEntity(AT, new MetaTileEntityHolder());
        assertTrue(MultimeshClient.isArriving(world, AT), "one that has not been told what it is");
        assertFalse(MultimeshClient.isPart(world, AT));

        world.setTileEntity(
                AT, holder(new MetaTileEntityItemBus(GTUtility.gregtechId("test_bus"), GTValues.LV, false)));
        assertFalse(MultimeshClient.isArriving(world, AT));
        assertTrue(MultimeshClient.isPart(world, AT));
    }

    @Test
    void anotherMachineAndAPlainBlockAreNeither() {
        TestMultiblock machine =
                TestMultiblock.place(world, AT, EnumFacing.NORTH, 1, new String[] {"X"}, new String[] {"S"});
        world.put(AT, new BlockMachine().getDefaultState());
        world.setTileEntity(AT, holder(machine));
        assertFalse(MultimeshClient.isArriving(world, AT));
        assertFalse(MultimeshClient.isPart(world, AT));

        world.put(AT, Blocks.GLASS.getDefaultState());
        assertFalse(MultimeshClient.isArriving(world, AT));
        assertFalse(MultimeshClient.isPart(world, AT));
    }

    private static MetaTileEntityHolder holder(MetaTileEntity machine) {
        return new MetaTileEntityHolder() {

            {
                setRawMetaTileEntity(machine);
            }
        };
    }
}
