package gregtech.api.configuration;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.api.capability.GregtechCapabilities;
import gregtech.api.capability.IEnergyContainer;
import gregtech.api.pipenet.WorldPipeGraphs;
import gregtech.common.pipelike.cable.tile.TileEntityCable;
import net.minecraft.init.Blocks;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

public class PipeFamilyEnergyTest {

    private static final BlockPos POS = new BlockPos(0, 64, 0);

    @BeforeAll
    static void bootstrap() {
        PipeFamilyTestSupport.bootstrap();
    }

    @Test
    void destinationExceptionDoesNotPermanentlyLatchTransferGuard() {
        ConfigurationTestWorld world = new ConfigurationTestWorld();
        TileEntityCable source = PipeFamilyTestSupport.cable(world, POS);
        PipeTestEnergyContainer sink = new PipeTestEnergyContainer();
        sink.throwNext = true;
        endpoint(world, POS.east(), sink);
        source.setConnection(EnumFacing.WEST, true, false);
        source.setConnection(EnumFacing.EAST, true, false);
        IEnergyContainer retained =
                source.getCapability(GregtechCapabilities.CAPABILITY_ENERGY_CONTAINER, EnumFacing.WEST);
        assertNotNull(retained);

        assertThrows(IllegalStateException.class, () -> retained.acceptEnergyFromNetwork(EnumFacing.WEST, 32, 1));
        assertEquals(1, retained.acceptEnergyFromNetwork(EnumFacing.WEST, 32, 1));

        assertEquals(2, sink.calls);
        assertEquals(31, sink.lastVoltage);
    }

    @Test
    void misreportedAcceptedAmperageIsClampedToOfferedRange() {
        ConfigurationTestWorld world = new ConfigurationTestWorld();
        TileEntityCable source = PipeFamilyTestSupport.cable(world, POS);
        PipeTestEnergyContainer sink = new PipeTestEnergyContainer();
        endpoint(world, POS.east(), sink);
        source.setConnection(EnumFacing.WEST, true, false);
        source.setConnection(EnumFacing.EAST, true, false);
        IEnergyContainer retained =
                source.getCapability(GregtechCapabilities.CAPABILITY_ENERGY_CONTAINER, EnumFacing.WEST);
        assertNotNull(retained);
        sink.returnedAmps = -10;

        assertEquals(0, retained.acceptEnergyFromNetwork(EnumFacing.WEST, 32, 2));
        sink.returnedAmps = 7;
        assertEquals(2, retained.acceptEnergyFromNetwork(EnumFacing.WEST, 32, 2));
    }

    @Test
    void retainedCapabilityRebindsAcrossSplitAndReconnectWithoutReacquisition() {
        ConfigurationTestWorld world = new ConfigurationTestWorld();
        TileEntityCable source = PipeFamilyTestSupport.cable(world, POS);
        PipeFamilyTestSupport.cable(world, POS.east());
        TileEntityCable output = PipeFamilyTestSupport.cable(world, POS.east(2));
        PipeTestEnergyContainer sink = new PipeTestEnergyContainer();
        endpoint(world, POS.east(3), sink);
        source.setConnection(EnumFacing.WEST, true, false);
        source.setConnection(EnumFacing.EAST, true, false);
        ((TileEntityCable) world.getTileEntity(POS.east())).setConnection(EnumFacing.EAST, true, false);
        output.setConnection(EnumFacing.EAST, true, false);
        IEnergyContainer retained =
                source.getCapability(GregtechCapabilities.CAPABILITY_ENERGY_CONTAINER, EnumFacing.WEST);
        assertNotNull(retained);
        assertEquals(1, retained.acceptEnergyFromNetwork(EnumFacing.WEST, 32, 1));

        source.setConnection(EnumFacing.EAST, false, false);
        assertEquals(0, retained.acceptEnergyFromNetwork(EnumFacing.WEST, 32, 1));
        source.setConnection(EnumFacing.EAST, true, false);
        assertEquals(1, retained.acceptEnergyFromNetwork(EnumFacing.WEST, 32, 1));

        assertEquals(2, sink.calls);
    }

    private static IEnergyContainer west(TileEntityCable source) {
        source.setConnection(EnumFacing.WEST, true, false);
        IEnergyContainer handler =
                source.getCapability(GregtechCapabilities.CAPABILITY_ENERGY_CONTAINER, EnumFacing.WEST);
        assertNotNull(handler);
        return handler;
    }

    @Test
    void theNearerOfTwoBranchesIsServedFirstAndEachPacketLosesWhatItsOwnRouteCosts() {
        ConfigurationTestWorld world = new ConfigurationTestWorld();
        TileEntityCable source = PipeFamilyTestSupport.cable(world, POS);
        TileEntityCable near = PipeFamilyTestSupport.cable(world, POS.south());
        TileEntityCable east = PipeFamilyTestSupport.cable(world, POS.east());
        TileEntityCable far = PipeFamilyTestSupport.cable(world, POS.east(2));
        PipeTestEnergyContainer nearSink = new PipeTestEnergyContainer();
        PipeTestEnergyContainer farSink = new PipeTestEnergyContainer();
        nearSink.returnedAmps = 1;
        endpoint(world, POS.south(2), nearSink);
        endpoint(world, POS.east(3), farSink);
        source.setConnection(EnumFacing.SOUTH, true, false);
        source.setConnection(EnumFacing.EAST, true, false);
        near.setConnection(EnumFacing.SOUTH, true, false);
        east.setConnection(EnumFacing.EAST, true, false);
        far.setConnection(EnumFacing.EAST, true, false);
        IEnergyContainer handler = west(source);

        assertEquals(1, handler.acceptEnergyFromNetwork(EnumFacing.WEST, 32, 1));
        assertEquals(1, nearSink.calls);
        assertEquals(0, farSink.calls, "one ampere goes no farther than the nearer machine");
        assertEquals(30, nearSink.lastVoltage, "less the loss of the two cables on its way");

        world.setTotalWorldTime(1);
        assertEquals(2, handler.acceptEnergyFromNetwork(EnumFacing.WEST, 32, 2));
        assertEquals(2, nearSink.calls);
        assertEquals(1, farSink.calls);
        assertEquals(29, farSink.lastVoltage, "less the loss of the three on its");
    }

    @Test
    void ofTwoMachinesEquallyNearTheOneAtTheLesserPositionIsServedFirst() {
        ConfigurationTestWorld world = new ConfigurationTestWorld();
        TileEntityCable source = PipeFamilyTestSupport.cable(world, POS);
        TileEntityCable north = PipeFamilyTestSupport.cable(world, POS.north());
        TileEntityCable south = PipeFamilyTestSupport.cable(world, POS.south());
        PipeTestEnergyContainer northSink = new PipeTestEnergyContainer();
        PipeTestEnergyContainer southSink = new PipeTestEnergyContainer();
        endpoint(world, POS.north(2), northSink);
        endpoint(world, POS.south(2), southSink);
        source.setConnection(EnumFacing.NORTH, true, false);
        source.setConnection(EnumFacing.SOUTH, true, false);
        north.setConnection(EnumFacing.NORTH, true, false);
        south.setConnection(EnumFacing.SOUTH, true, false);

        assertEquals(1, west(source).acceptEnergyFromNetwork(EnumFacing.WEST, 32, 1));

        assertEquals(1, northSink.calls);
        assertEquals(0, southSink.calls);
    }

    /** A machine that starts to offer a container tells nobody; every cable looks round every 200 ticks. */
    @Test
    void aMachineThatStartsOfferingAContainerIsFoundWhenTheCablesNextLookRound() {
        ConfigurationTestWorld world = new ConfigurationTestWorld();
        TileEntityCable source = PipeFamilyTestSupport.cable(world, POS);
        PipeTestEnergyContainer sink = new PipeTestEnergyContainer();
        PipeTestEndpoint endpoint = endpoint(world, POS.east(), sink);
        endpoint.enabled = false;
        source.setConnection(EnumFacing.EAST, true, false);
        IEnergyContainer handler = west(source);
        assertEquals(0, handler.acceptEnergyFromNetwork(EnumFacing.WEST, 32, 1));

        endpoint.enabled = true;
        world.setTotalWorldTime(199);
        WorldPipeGraphs.tick(world);
        assertEquals(0, handler.acceptEnergyFromNetwork(EnumFacing.WEST, 32, 1), "not on a tick between two looks");
        world.setTotalWorldTime(200);
        WorldPipeGraphs.tick(world);

        assertEquals(1, handler.acceptEnergyFromNetwork(EnumFacing.WEST, 32, 1));
        assertEquals(1, sink.calls);
    }

    @Test
    void replacedSourceTileCannotKeepUsingItsOldCapability() {
        ConfigurationTestWorld world = new ConfigurationTestWorld();
        TileEntityCable source = PipeFamilyTestSupport.cable(world, POS);
        PipeTestEnergyContainer sink = new PipeTestEnergyContainer();
        endpoint(world, POS.east(), sink);
        source.setConnection(EnumFacing.WEST, true, false);
        source.setConnection(EnumFacing.EAST, true, false);
        IEnergyContainer retained =
                source.getCapability(GregtechCapabilities.CAPABILITY_ENERGY_CONTAINER, EnumFacing.WEST);
        assertNotNull(retained);
        world.put(POS, new TileEntity() {}, Blocks.AIR.getDefaultState());

        assertEquals(0, retained.acceptEnergyFromNetwork(EnumFacing.WEST, 32, 1));
        assertEquals(0, sink.calls);
    }

    @Test
    void aPacketCrossesALongStraightLineAndLosesWhatEveryCableOfItCosts() {
        ConfigurationTestWorld world = new ConfigurationTestWorld();
        TileEntityCable[] cables = new TileEntityCable[100];
        for (int i = 0; i < cables.length; i++) cables[i] = PipeFamilyTestSupport.cable(world, POS.east(i));
        PipeTestEnergyContainer sink = new PipeTestEnergyContainer();
        endpoint(world, POS.east(cables.length), sink);
        for (TileEntityCable cable : cables) cable.setConnection(EnumFacing.EAST, true, false);

        assertEquals(1, west(cables[0]).acceptEnergyFromNetwork(EnumFacing.WEST, 128, 1));

        assertEquals(1, sink.calls);
        assertEquals(128 - cables.length, sink.lastVoltage);
        for (TileEntityCable cable : cables) assertEquals(1, cable.getAverageAmperage() * 20, 1e-9);
    }

    private static PipeTestEndpoint endpoint(ConfigurationTestWorld world, BlockPos pos, PipeTestEnergyContainer sink) {
        PipeTestEndpoint endpoint =
                new PipeTestEndpoint().provide(GregtechCapabilities.CAPABILITY_ENERGY_CONTAINER, sink);
        world.put(pos, endpoint, Blocks.CHEST.getDefaultState());
        return endpoint;
    }
}
