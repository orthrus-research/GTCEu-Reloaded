package gregtech.api.configuration;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.api.pipenet.WorldPipeGraphs;
import gregtech.api.pipenet.engine.PipeGraph;
import gregtech.api.pipenet.engine.PipeNode;
import gregtech.api.unification.material.Materials;
import gregtech.api.unification.material.properties.ItemPipeProperties;
import gregtech.api.util.TaskScheduler;
import gregtech.common.pipelike.itempipe.BlockItemPipe;
import gregtech.common.pipelike.itempipe.ItemPipeType;
import gregtech.common.pipelike.itempipe.tile.TileEntityItemPipe;
import gregtech.common.pipelike.laser.BlockLaserPipe;
import gregtech.common.pipelike.laser.LaserPipeType;
import gregtech.common.pipelike.laser.tile.TileEntityLaserPipe;
import gregtech.common.pipelike.optical.BlockOpticalPipe;
import gregtech.common.pipelike.optical.OpticalPipeType;
import gregtech.common.pipelike.optical.tile.TileEntityOpticalPipe;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.storage.MapStorage;
import net.minecraftforge.items.CapabilityItemHandler;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The pipes of one dimension stay apart from those of another that keeps its data in the same place, the files the old
 * nets left in a world are let be, and a pipe is in its graph from the moment its tile loads.
 */
public class PipeDimensionIsolationTest {

    private static final BlockPos POS = new BlockPos(3, 64, 7);
    private static final String[] OLD_NET_FILES = {
        "gregtech.e_net",
        "gregtech.item_pipe_net",
        "gregtech.fluid_pipe_net",
        "gregtech.laser_pipe_net",
        "gregtech.optical_pipe_net"
    };

    @TempDir
    Path directory;

    @BeforeAll
    static void bootstrap() {
        PipeFamilyTestSupport.bootstrap();
        ItemPipeTransportFixture.bootstrap();
    }

    /** Every dimension but the overworld keeps its data with the overworld's, so one name would serve them all. */
    @Test
    void pipesAtOnePlaceInTwoDimensionsThatShareTheirDataAreInGraphsOfTheirOwn() {
        MapStorage shared = new MapStorage(null);
        PipeDimensionWorld overworld = world(0, shared);
        PipeDimensionWorld nether = world(-1, shared);
        for (Class<?> kind : new Class<?>[] {ItemPipeType.class, LaserPipeType.class, OpticalPipeType.class}) {
            assertNotSame(WorldPipeGraphs.graph(overworld, kind), WorldPipeGraphs.graph(nether, kind));
        }
        TileEntityItemPipe first = item(overworld, POS);
        TileEntityItemPipe second = item(nether, POS);
        ItemStackHandler firstDestination = new ItemStackHandler(1);
        ItemStackHandler secondDestination = new ItemStackHandler(1);
        overworld.put(
                POS.east(),
                new PipeTestEndpoint().provide(CapabilityItemHandler.ITEM_HANDLER_CAPABILITY, firstDestination),
                Blocks.CHEST.getDefaultState());
        nether.put(
                POS.east(),
                new PipeTestEndpoint().provide(CapabilityItemHandler.ITEM_HANDLER_CAPABILITY, secondDestination),
                Blocks.CHEST.getDefaultState());
        for (TileEntityItemPipe pipe : new TileEntityItemPipe[] {first, second}) {
            pipe.setConnection(EnumFacing.WEST, true, false);
            pipe.setConnection(EnumFacing.EAST, true, false);
        }
        PipeNode firstNode = first.graphNode();
        PipeNode secondNode = second.graphNode();
        assertNotNull(firstNode);
        assertNotNull(secondNode);
        assertNotSame(firstNode, secondNode);
        assertNotSame(first.pipeGraph(), second.pipeGraph());
        assertSame(firstNode, first.pipeGraph().at(POS.getX(), POS.getY(), POS.getZ()));
        assertSame(secondNode, second.pipeGraph().at(POS.getX(), POS.getY(), POS.getZ()));
        IItemHandler retained = second.getCapability(CapabilityItemHandler.ITEM_HANDLER_CAPABILITY, EnumFacing.WEST);
        assertNotNull(retained);

        first.invalidate();

        assertNull(first.pipeGraph().at(POS.getX(), POS.getY(), POS.getZ()), "the overworld's pipe is gone");
        assertSame(secondNode, second.pipeGraph().at(POS.getX(), POS.getY(), POS.getZ()), "the Nether's is not");
        assertFalse(secondNode.removed());
        assertTrue(
                retained.insertItem(0, new ItemStack(Blocks.COBBLESTONE), false).isEmpty());
        assertEquals(1, secondDestination.getStackInSlot(0).getCount());
        assertTrue(firstDestination.getStackInSlot(0).isEmpty());
    }

    @Test
    void theFilesTheOldNetsLeftAreNeitherReadNorWrittenAndTheGraphsLeaveNone() throws IOException {
        PipeDimensionSaveHandler files = new PipeDimensionSaveHandler(this.directory);
        byte[] left = {'o', 'l', 'd', ' ', 'n', 'e', 't', 's'};
        for (String name : OLD_NET_FILES) {
            Files.write(files.getMapFileFromName(name).toPath(), left);
            Files.write(files.getMapFileFromName(name + ".-1").toPath(), left);
        }
        PipeDimensionGlobalStorage shared = new PipeDimensionGlobalStorage(files);
        PipeDimensionWorld overworld = world(0, shared);
        PipeDimensionWorld nether = world(-1, shared);
        for (PipeDimensionWorld world : new PipeDimensionWorld[] {overworld, nether}) {
            TileEntityItemPipe item = item(world, POS);
            item.setConnection(EnumFacing.WEST, true, false);
            TileEntityOpticalPipe optical = optical(world, POS.east(5));
            optical.setConnection(EnumFacing.WEST, true, false);
            TileEntityLaserPipe laser = laser(world, POS.east(9));
            laser.setConnection(EnumFacing.NORTH, true, false);
            assertNotNull(item.graphNode());
            assertNotNull(optical.graphNode());
            assertNotNull(laser.graphNode());
            WorldPipeGraphs.tick(world);
        }
        shared.saveAllData();
        overworld.getPerWorldStorage().saveAllData();
        nether.getPerWorldStorage().saveAllData();

        assertEquals(Set.of("gregtech.pipe_graphs", "gregtech.pipe_graphs.-1"), shared.asked);
        for (String name : OLD_NET_FILES) {
            assertArrayEquals(
                    left, Files.readAllBytes(files.getMapFileFromName(name).toPath()));
            assertArrayEquals(
                    left,
                    Files.readAllBytes(files.getMapFileFromName(name + ".-1").toPath()));
        }
        File[] kept = files.getMapFileFromName("any").getParentFile().listFiles();
        assertNotNull(kept);
        assertEquals(2 * OLD_NET_FILES.length, kept.length, "a graph is made of the loaded pipes and is never saved");
    }

    @Test
    void aPipeIsInItsGraphWithItsSavedFacesAsSoonAsItsTileLoads() {
        PipeDimensionWorld world = world(-1, new MapStorage(null));
        TileEntityOpticalPipe saved = optical(world, POS);
        saved.setPaintingColor(0x13579B);
        saved.setConnection(EnumFacing.WEST, true, false);
        saved.setConnection(EnumFacing.EAST, true, false);
        NBTTagCompound data = saved.writeToNBT(new NBTTagCompound());
        saved.invalidate();

        PipeGraph graph = WorldPipeGraphs.graph(world, OpticalPipeType.class);
        assertNull(graph.at(POS.getX(), POS.getY(), POS.getZ()));
        TileEntityOpticalPipe loaded = new TileEntityOpticalPipe();
        loaded.readFromNBT(data);
        world.put(POS, loaded, saved.getPipeBlock().getDefaultState());
        assertNull(graph.at(POS.getX(), POS.getY(), POS.getZ()), "not before its tile loads");
        loaded.onLoad();

        PipeNode node = graph.at(POS.getX(), POS.getY(), POS.getZ());
        assertNotNull(node);
        assertSame(loaded, node.payload);
        assertEquals(loaded.getConnections(), node.open());
        assertEquals((1 << EnumFacing.WEST.getIndex()) | (1 << EnumFacing.EAST.getIndex()), node.open());
        assertNull(TaskScheduler.get(world), "and nothing is put off to a later tick");
        loaded.onLoad();
        assertSame(node, graph.at(POS.getX(), POS.getY(), POS.getZ()), "a second load enters it no second time");
        assertEquals(1, graph.size());
    }

    @Test
    void aTileThatIsNotTheLiveOneAtItsPlaceEntersNoGraph() {
        PipeDimensionWorld world = world(-1, new MapStorage(null));
        PipeGraph graph = WorldPipeGraphs.graph(world, OpticalPipeType.class);
        BlockOpticalPipe block = opticalBlock();

        // a tile that was told its world and position while another tile stands there
        world.put(POS, new TileEntityOpticalPipe(), block.getDefaultState());
        TileEntityOpticalPipe stranger = new TileEntityOpticalPipe();
        stranger.setWorld(world);
        stranger.setPos(POS);
        stranger.setPipeData(block, OpticalPipeType.NORMAL);
        assertNull(stranger.graphNode());
        stranger.onLoad();
        assertEquals(0, graph.size());

        // a tile that stands at one position and believes itself at another
        TileEntityOpticalPipe moved = new TileEntityOpticalPipe();
        world.put(POS, moved, block.getDefaultState());
        moved.setPos(POS.up());
        moved.setPipeData(block, OpticalPipeType.NORMAL);
        assertNull(moved.graphNode());
        assertEquals(0, graph.size());

        TileEntityOpticalPipe invalid = optical(world, POS);
        invalid.invalidate();
        assertNull(invalid.graphNode());
        assertEquals(0, graph.size());

        TileEntityOpticalPipe live = optical(world, POS);
        PipeNode entered = live.graphNode();
        assertNotNull(entered);
        assertEquals(1, graph.size());
        TileEntityOpticalPipe successor = optical(world, POS);
        assertNull(live.graphNode(), "nor does one that was live stay once another takes its place");
        assertTrue(entered.removed());
        assertSame(successor, successor.graphNode().payload);
        assertEquals(1, graph.size());
    }

    private static PipeDimensionWorld world(int dimension, MapStorage global) {
        return new PipeDimensionWorld(dimension, global, new MapStorage(null));
    }

    private static TileEntityItemPipe item(PipeDimensionWorld world, BlockPos pos) {
        BlockItemPipe block = new BlockItemPipe(ItemPipeType.NORMAL, Materials.Tin.getRegistry());
        block.addPipeMaterial(Materials.Tin, new ItemPipeProperties(4096, 0.5f));
        TileEntityItemPipe pipe = new TileEntityItemPipe();
        world.put(pos, pipe, block.getDefaultState());
        pipe.setPipeData(block, ItemPipeType.NORMAL, Materials.Tin);
        return pipe;
    }

    private static BlockOpticalPipe opticalBlock() {
        BlockOpticalPipe block = new BlockOpticalPipe(OpticalPipeType.NORMAL);
        block.setRegistryName("gregtech", "pipe_dimension_test_optical");
        return block;
    }

    private static TileEntityOpticalPipe optical(PipeDimensionWorld world, BlockPos pos) {
        BlockOpticalPipe block = opticalBlock();
        TileEntityOpticalPipe pipe = new TileEntityOpticalPipe();
        world.put(pos, pipe, block.getDefaultState());
        pipe.setPipeData(block, OpticalPipeType.NORMAL);
        return pipe;
    }

    private static TileEntityLaserPipe laser(PipeDimensionWorld world, BlockPos pos) {
        BlockLaserPipe block = new BlockLaserPipe(LaserPipeType.NORMAL);
        TileEntityLaserPipe pipe = new TileEntityLaserPipe();
        world.put(pos, pipe, block.getDefaultState());
        pipe.setPipeData(block, LaserPipeType.NORMAL);
        return pipe;
    }
}
