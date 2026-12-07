package gregtech.api.configuration;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.api.capability.GregtechDataCodes;
import gregtech.api.capability.GregtechTileCapabilities;
import gregtech.api.capability.ILaserContainer;
import gregtech.api.capability.IOpticalComputationProvider;
import gregtech.api.network.PacketDataList;
import gregtech.api.util.TaskScheduler;
import gregtech.common.pipelike.beam.net.BeamPipeNet;
import gregtech.common.pipelike.beam.net.BeamRoutePath;
import gregtech.common.pipelike.beam.tile.TileEntityBeamPipe;
import gregtech.common.pipelike.laser.tile.TileEntityLaserPipe;
import gregtech.common.pipelike.optical.tile.TileEntityOpticalPipe;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;
import net.minecraft.network.play.server.SPacketUpdateTileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.Side;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Laser and optical pipes share the beam pipe bases and keep their own line shape, glow timing and saved data. */
public class PipeFamilyBeamTest {

    private static final BlockPos POS = new BlockPos(0, 64, 0);

    @BeforeAll
    static void bootstrap() {
        PipeFamilyTestSupport.bootstrap();
    }

    @ParameterizedTest
    @ValueSource(strings = {"laser", "optical"})
    void aLineIsOneNetThatRoutesFromItsOpenEndToTheFarEndpoint(String family) {
        ConfigurationTestWorld world = new ConfigurationTestWorld();
        TileEntityBeamPipe<?, ?, ?>[] line = line(world, family);
        BeamPipeNet<?, ?> net = line[0].getPipeNet();
        assertNotNull(net);
        for (TileEntityBeamPipe<?, ?, ?> pipe : line) {
            assertSame(net, pipe.getPipeNet());
        }
        assertEquals(line.length, net.getAllNodes().size());

        BeamRoutePath<?> route = net.getNetData(POS, EnumFacing.WEST);
        assertNotNull(route);
        assertSame(line[2], route.getTargetPipe());
        assertEquals(EnumFacing.EAST, route.getTargetFacing());
        assertEquals(3, route.getDistance());
    }

    @ParameterizedTest
    @ValueSource(strings = {"laser", "optical"})
    void aRequestThatReachesTheEndpointLightsTheLineAtMostOnceASecond(String family) {
        ConfigurationTestWorld world = new ConfigurationTestWorld();
        TileEntityBeamPipe<?, ?, ?>[] line = line(world, family);
        assertTrue(request(line[0], family));
        for (TileEntityBeamPipe<?, ?, ?> pipe : line) {
            assertTrue(pipe.isActive());
        }

        line[1].setActive(false, -1);
        world.setTotalWorldTime(19);
        assertTrue(request(line[0], family));
        assertFalse(line[1].isActive(), "The line is walked at most once a second");
        world.setTotalWorldTime(20);
        assertTrue(request(line[0], family));
        assertTrue(line[1].isActive());
    }

    @Test
    void laserLinesRunStraightAndOpticalCablesJoinTwoNeighbours() {
        ConfigurationTestWorld world = new ConfigurationTestWorld();
        TileEntityLaserPipe laser = PipeFamilyTestSupport.laser(world, POS);
        TileEntityLaserPipe turnedLaser = PipeFamilyTestSupport.laser(world, POS.east());
        turnedLaser.setConnection(EnumFacing.NORTH, true, false);
        laser.setConnection(EnumFacing.EAST, true, false);
        assertFalse(laser.isConnected(EnumFacing.EAST), "The pipe beside it would turn");
        laser.setConnection(EnumFacing.WEST, true, false);
        laser.setConnection(EnumFacing.NORTH, true, false);
        assertEquals(sides(EnumFacing.WEST), laser.getConnections());

        TileEntityOpticalPipe optical = PipeFamilyTestSupport.optical(world, POS.south(4));
        TileEntityOpticalPipe fullOptical =
                PipeFamilyTestSupport.optical(world, POS.south(4).east());
        fullOptical.setConnection(EnumFacing.NORTH, true, false);
        fullOptical.setConnection(EnumFacing.SOUTH, true, false);
        optical.setConnection(EnumFacing.EAST, true, false);
        assertFalse(optical.isConnected(EnumFacing.EAST), "The pipe beside it already joins two");
        optical.setConnection(EnumFacing.WEST, true, false);
        optical.setConnection(EnumFacing.NORTH, true, false);
        optical.setConnection(EnumFacing.SOUTH, true, false);
        assertEquals(sides(EnumFacing.WEST, EnumFacing.NORTH), optical.getConnections());
    }

    @ParameterizedTest
    @ValueSource(strings = {"laser", "optical"})
    void eachMarkKeepsAPipeLitForTheFullDuration(String family) {
        ConfigurationTestWorld world = new ConfigurationTestWorld();
        TileEntityBeamPipe<?, ?, ?> pipe = line(world, family)[0];
        pipe.setActive(true, 100);
        tick(world, 60);
        pipe.setActive(true, 100);
        tick(world, 40);
        // before, an optical pipe went dark here, 100 ticks after lighting up, though it was marked in between
        assertTrue(pipe.isActive(), "A pipe stays lit for the full duration after each mark");
        tick(world, 60);
        assertFalse(pipe.isActive());
    }

    @ParameterizedTest
    @ValueSource(strings = {"laser", "optical"})
    void aRemovedPipeEndsItsGlowWithoutAnotherUpdate(String family) {
        ConfigurationTestWorld world = new ConfigurationTestWorld();
        TileEntityBeamPipe<?, ?, ?> pipe = line(world, family)[0];
        pipe.setActive(true, 100);
        assertNotNull(pipe.getUpdatePacket());
        pipe.invalidate();

        tick(world, 100);
        assertTrue(pipe.isActive(), "The task leaves a removed pipe alone");
        assertNull(pipe.getUpdatePacket());
    }

    @ParameterizedTest
    @ValueSource(strings = {"laser", "optical"})
    void anUnloadedPipeIsLeftAloneUntilItLoadsAgain(String family) {
        ConfigurationTestWorld world = new ConfigurationTestWorld();
        TileEntityBeamPipe<?, ?, ?> pipe = line(world, family)[0];
        pipe.setActive(true, 100);
        // a chunk unload does not invalidate its tiles; the test world fails any read of an unloaded position
        world.unloaded.add(pipe.getPos());
        pipe.onChunkUnload();

        tick(world, 200);
        assertTrue(pipe.isActive(), "The task leaves an unloaded pipe, and its chunk, alone");
    }

    @ParameterizedTest
    @ValueSource(strings = {"laser", "optical"})
    void anUpdatePacketAnotherModSendsIsReadForWhatItIs(String family) {
        ConfigurationTestWorld server = new ConfigurationTestWorld();
        TileEntityBeamPipe<?, ?, ?> lit = line(server, family)[0];
        lit.setActive(true, 100);
        ConfigurationTestWorld client = new ConfigurationTestWorld();
        TileEntityBeamPipe<?, ?, ?> shown = line(client, family)[0];

        // a packet without GregTech's data
        shown.onDataPacket(null, new SPacketUpdateTileEntity(shown.getPos(), 0, new NBTTagCompound()));
        assertFalse(shown.isActive());
        // the tile's own update tag, sent in an update packet as some mods do
        shown.onDataPacket(null, new SPacketUpdateTileEntity(shown.getPos(), 0, lit.getUpdateTag()));
        assertTrue(shown.isActive());
    }

    @Test
    void eachFamilyAnnouncesItsLitStateUnderItsOwnDataCode() {
        ConfigurationTestWorld world = new ConfigurationTestWorld();
        TileEntityLaserPipe laser = PipeFamilyTestSupport.laser(world, POS);
        TileEntityOpticalPipe optical = PipeFamilyTestSupport.optical(world, POS.south(4));
        laser.setActive(true, 100);
        optical.setActive(true, 100);

        assertEquals(Boolean.TRUE, activeUpdate(laser.getUpdatePacket(), GregtechDataCodes.PIPE_LASER_ACTIVE));
        assertEquals(Boolean.TRUE, activeUpdate(optical.getUpdatePacket(), GregtechDataCodes.PIPE_OPTICAL_ACTIVE));
    }

    @ParameterizedTest
    @ValueSource(strings = {"laser", "optical"})
    void aPipeSavesItsLitStateAndSendsItWithTheChunk(String family) {
        ConfigurationTestWorld world = new ConfigurationTestWorld();
        TileEntityBeamPipe<?, ?, ?> pipe = line(world, family)[0];
        pipe.setActive(true, 100);

        NBTTagCompound tag = pipe.writeToNBT(new NBTTagCompound());
        assertTrue(tag.getBoolean("Active"));
        ConfigurationTestWorld loadedWorld = new ConfigurationTestWorld();
        TileEntityBeamPipe<?, ?, ?> loaded =
                family.equals("laser") ? new TileEntityLaserPipe() : new TileEntityOpticalPipe();
        loadedWorld.put(POS, loaded, world.getBlockState(POS));
        loaded.readFromNBT(tag);
        assertTrue(loaded.isActive());

        PacketBuffer sync = new PacketBuffer(Unpooled.buffer());
        try {
            pipe.writeInitialSyncData(sync);
            ConfigurationTestWorld clientWorld = new ConfigurationTestWorld();
            TileEntityBeamPipe<?, ?, ?> client =
                    family.equals("laser") ? new TileEntityLaserPipe() : new TileEntityOpticalPipe();
            clientWorld.put(POS, client, world.getBlockState(POS));
            client.receiveInitialSyncData(sync);
            // before, an optical pipe sent no lit state, so a client that loaded its chunk saw it dark
            assertTrue(client.isActive());
            assertEquals(0, sync.readableBytes());
        } finally {
            sync.release();
        }
    }

    /** Three pipes from {@link #POS} eastwards, open to the west, with an endpoint east of the last. */
    private static TileEntityBeamPipe<?, ?, ?>[] line(ConfigurationTestWorld world, String family) {
        boolean laser = family.equals("laser");
        TileEntityBeamPipe<?, ?, ?>[] line = new TileEntityBeamPipe<?, ?, ?>[3];
        for (int i = 0; i < line.length; i++) {
            BlockPos pos = POS.east(i);
            line[i] = laser ? PipeFamilyTestSupport.laser(world, pos) : PipeFamilyTestSupport.optical(world, pos);
        }
        PipeTestEndpoint endpoint = new PipeTestEndpoint();
        if (laser) {
            endpoint.provide(GregtechTileCapabilities.CAPABILITY_LASER, new PipeTestEnergyContainer());
        } else {
            endpoint.provide(
                    GregtechTileCapabilities.CABABILITY_COMPUTATION_PROVIDER, new PipeTestComputationProvider(22));
        }
        world.put(POS.east(line.length), endpoint, Blocks.CHEST.getDefaultState());
        line[0].setConnection(EnumFacing.WEST, true, false);
        for (TileEntityBeamPipe<?, ?, ?> pipe : line) {
            pipe.setConnection(EnumFacing.EAST, true, false);
        }
        return line;
    }

    /** Sends a request into the line through the open face of its first pipe; true if the endpoint took it. */
    private static boolean request(TileEntityBeamPipe<?, ?, ?> pipe, String family) {
        if (family.equals("laser")) {
            ILaserContainer handler = pipe.getCapability(GregtechTileCapabilities.CAPABILITY_LASER, EnumFacing.WEST);
            return handler != null && handler.acceptEnergyFromNetwork(EnumFacing.WEST, 32, 1) > 0;
        }
        IOpticalComputationProvider handler =
                pipe.getCapability(GregtechTileCapabilities.CABABILITY_COMPUTATION_PROVIDER, EnumFacing.WEST);
        return handler != null && handler.requestCWUt(1, false, new ArrayList<>()) > 0;
    }

    private static int sides(EnumFacing... sides) {
        int connections = 0;
        for (EnumFacing side : sides) {
            connections |= 1 << side.getIndex();
        }
        return connections;
    }

    private static void tick(ConfigurationTestWorld world, int ticks) {
        for (int i = 0; i < ticks; i++) {
            TaskScheduler.onWorldTick(new TickEvent.WorldTickEvent(Side.SERVER, TickEvent.Phase.START, world));
        }
    }

    /** The lit state a pipe's pending updates announce under the data code, or null if they don't. */
    private static Boolean activeUpdate(SPacketUpdateTileEntity packet, int dataCode) {
        assertNotNull(packet);
        Boolean[] active = new Boolean[1];
        PacketDataList.forEachEncoded(packet.getNbtCompound().getByteArray("d"), (discriminator, data) -> {
            if (discriminator == dataCode) active[0] = data.readBoolean();
        });
        return active[0];
    }
}
