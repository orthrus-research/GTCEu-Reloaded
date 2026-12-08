package gregtech.common.pipelike.expectations;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gregtech.Bootstrap;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntityHolder;
import gregtech.api.pipenet.longdist.BlockLongDistancePipe;
import gregtech.api.pipenet.longdist.ILDEndpoint;
import gregtech.api.pipenet.longdist.LongDistanceNetwork;
import gregtech.common.blocks.MetaBlocks;
import gregtech.common.pipelike.expectations.PipeProbes.ItemBin;
import gregtech.common.pipelike.itempipe.longdistance.LDItemPipeType;
import gregtech.common.pipelike.itempipe.longdistance.MetaTileEntityLDItemEndpoint;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagLong;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.items.CapabilityItemHandler;
import net.minecraftforge.items.IItemHandler;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * A long distance pipeline that runs through cubes which unload and load while others stay loaded. The network
 * knows its pipes and its endpoints by where they stand: nothing is loaded to look at them, an end that is not
 * loaded stays the other end's partner, and a pipeline that is cut or mended beside an unloaded stretch is divided
 * and joined by what it recorded.
 */
class LongDistancePipelineInACubicWorldTest {

    /** The pipes between the two ends; the ends stand further apart than a pipeline has to be long. */
    private static final int PIPES = 60;

    private static final int Y = 69;
    private static final int Z = 5;

    private PipeBedWorld world;
    private BlockLongDistancePipe pipe;
    private MetaTileEntityLDItemEndpoint in;
    private MetaTileEntityLDItemEndpoint out;
    private ItemBin bin;

    private static final class Holder extends MetaTileEntityHolder {

        void attach(MetaTileEntity machine) {
            setRawMetaTileEntity(machine);
        }
    }

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
    }

    /** An input end at 0, pipes from 1 to {@link #PIPES}, an output end after them and a bin behind that. */
    @BeforeEach
    void pipeline() {
        world = new PipeBedWorld();
        pipe = MetaBlocks.LD_ITEM_PIPE;
        assertTrue(PIPES + 1 >= LDItemPipeType.INSTANCE.getMinLength());
        for (int x = 1; x <= PIPES; x++) placePipe(at(x));
        in = endpoint(at(0), "in");
        out = endpoint(at(PIPES + 1), "out");
        bin = new ItemBin(64);
        world.put(at(PIPES + 2), bin, Blocks.STONE.getDefaultState());
        assertEquals(0, world.unloadedReads);
    }

    private static BlockPos at(int x) {
        return new BlockPos(x, Y, Z);
    }

    private void placePipe(BlockPos pos) {
        IBlockState state = pipe.getDefaultState();
        world.setBlockState(pos, state, 3);
        pipe.onBlockPlacedBy(world, pos, state, null, ItemStack.EMPTY);
    }

    private void breakPipe(BlockPos pos) {
        IBlockState state = world.getBlockState(pos);
        world.setBlockState(pos, Blocks.AIR.getDefaultState(), 3);
        pipe.breakBlock(world, pos, state);
    }

    /** An endpoint that takes the pipeline at its east side when it is an input and at its west side as an output. */
    private MetaTileEntityLDItemEndpoint endpoint(BlockPos pos, String name) {
        MetaTileEntityLDItemEndpoint endpoint = bare(name);
        world.put(pos, holderOf(endpoint), Blocks.CHEST.getDefaultState());
        endpoint.setFrontFacing(EnumFacing.WEST);
        return endpoint;
    }

    private static MetaTileEntityLDItemEndpoint bare(String name) {
        return new MetaTileEntityLDItemEndpoint(new ResourceLocation("gregtech", "test_ld_endpoint_" + name));
    }

    private static Holder holderOf(MetaTileEntity machine) {
        Holder holder = new Holder();
        holder.attach(machine);
        return holder;
    }

    private LongDistanceNetwork network(int x) {
        return LongDistanceNetwork.get(world, at(x));
    }

    /** How many of eight ingots handed to the input end arrive in the bin behind the output end. */
    private long sent() {
        long before = bin.received;
        IItemHandler handler = in.getCapability(CapabilityItemHandler.ITEM_HANDLER_CAPABILITY, EnumFacing.WEST);
        assertNotNull(handler);
        handler.insertItem(0, new ItemStack(Items.IRON_INGOT, 8), false);
        return bin.received - before;
    }

    /** Unloads the cube the output end and the bin stand in; answers what the output end saved. */
    private NBTTagCompound unloadTheFarEnd() {
        BlockPos cube = PipeBedWorld.cubeOf(at(PIPES + 1));
        NBTTagCompound saved = out.writeToNBT(new NBTTagCompound());
        world.unloadCube(cube, tile -> null);
        world.tilesLeft();
        return saved;
    }

    /** Loads the far cube again with an output end read from what the old one saved, and the bin as it was. */
    private MetaTileEntityLDItemEndpoint loadTheFarEnd(NBTTagCompound saved) {
        MetaTileEntityLDItemEndpoint fresh = bare("out");
        Holder holder = holderOf(fresh);
        fresh.readFromNBT(saved);
        Map<BlockPos, TileEntity> standing = new HashMap<>();
        standing.put(at(PIPES + 1), holder);
        standing.put(at(PIPES + 2), bin);
        world.loadCube(PipeBedWorld.cubeOf(at(PIPES + 1)), standing, Collections.singleton(holder), false);
        return fresh;
    }

    @Test
    void thePipelineLinksItsTwoEndsAndCarriesItems() {
        assertTrue(in.isInput());
        assertTrue(out.isOutput());
        assertSame(out, in.getLink());
        assertSame(network(0), network(PIPES + 1));
        assertEquals(PIPES + 2, network(0).getTotalSize());
        assertEquals(2, network(0).getEndpointAmount());
        assertEquals(8, sent());
    }

    @Test
    void anEndWhoseCubeUnloadsStaysTheOtherEndsPartnerAndIsFoundAgainWhenItLoads() {
        assertEquals(8, sent());
        LongDistanceNetwork before = network(0);

        NBTTagCompound saved = unloadTheFarEnd();

        assertNull(in.getLink());
        assertEquals(0, sent());
        assertSame(before, network(0));
        assertSame(before, network(PIPES + 1));
        assertEquals(2, before.getEndpointAmount());
        assertEquals(PIPES + 2, before.getTotalSize());
        assertEquals(at(PIPES + 1), before.getActiveOutput());
        assertEquals(0, world.unloadedReads);

        MetaTileEntityLDItemEndpoint fresh = loadTheFarEnd(saved);

        assertNotSame(out, fresh);
        assertSame(fresh, in.getLink());
        assertSame(before, network(0));
        assertEquals(PIPES + 2, before.getTotalSize());
        assertEquals(8, sent());
        assertEquals(0, world.unloadedReads);
    }

    @Test
    void theEndThatLoadsAgainFindsItsPartnerWithoutTheNetworkBeingMadeAnew() {
        NBTTagCompound saved = unloadTheFarEnd();
        LongDistanceNetwork before = network(0);

        MetaTileEntityLDItemEndpoint fresh = loadTheFarEnd(saved);

        assertSame(in, fresh.getLink());
        assertSame(before, network(0));
        assertSame(before, network(PIPES + 1));
        assertEquals(2, before.getEndpointAmount());
    }

    @Test
    void aPipelineCutBesideAnUnloadedStretchFallsIntoTwoByItsRecordAndIsMendedByIt() {
        // the cube from 32 to 47 holds pipes only
        world.unloadCube(PipeBedWorld.cubeOf(at(40)), tile -> null);
        world.tilesLeft();

        breakPipe(at(10));

        LongDistanceNetwork near = network(0);
        LongDistanceNetwork far = network(PIPES + 1);
        assertNotNull(near);
        assertNotNull(far);
        assertNotSame(near, far);
        assertNull(network(10));
        assertSame(near, network(9));
        assertSame(far, network(11));
        assertSame(far, network(40));
        assertEquals(10, near.getTotalSize());
        assertEquals(PIPES + 2 - 11, far.getTotalSize());
        assertEquals(1, near.getEndpointAmount());
        assertEquals(1, far.getEndpointAmount());
        assertNull(in.getLink());
        assertEquals(0, sent());

        placePipe(at(10));

        assertSame(network(0), network(PIPES + 1));
        assertSame(network(0), network(40));
        assertEquals(PIPES + 2, network(0).getTotalSize());
        assertEquals(2, network(0).getEndpointAmount());
        assertSame(out, in.getLink());
        assertEquals(8, sent());
        assertEquals(0, world.unloadedReads);
    }

    @Test
    void aPipePlacedAtTheFaceOfAnUnloadedCubeJoinsThePipelineRecordedThere() {
        breakPipe(at(31));
        assertNotSame(network(0), network(PIPES + 1));
        world.unloadCube(PipeBedWorld.cubeOf(at(40)), tile -> null);
        world.tilesLeft();

        placePipe(at(31));

        assertSame(network(0), network(PIPES + 1));
        assertEquals(PIPES + 2, network(0).getTotalSize());
        assertSame(out, in.getLink());
        assertEquals(0, world.unloadedReads);
    }

    @Test
    void aPipeThatClosesARingJoinsItsNetworkOnce() {
        placePipe(new BlockPos(1, Y, 20));
        placePipe(new BlockPos(2, Y, 20));
        placePipe(new BlockPos(2, Y, 21));
        placePipe(new BlockPos(1, Y, 21));

        LongDistanceNetwork ring = LongDistanceNetwork.get(world, new BlockPos(1, Y, 20));
        assertNotNull(ring);
        assertEquals(4, ring.getTotalSize());
        assertSame(ring, LongDistanceNetwork.get(world, new BlockPos(1, Y, 21)));
        assertSame(ring, LongDistanceNetwork.get(world, new BlockPos(2, Y, 21)));
    }

    @Test
    void aPipeOfTheOtherKindBesideThePipelineIsNoPartOfIt() {
        BlockPos beside = new BlockPos(20, Y, Z + 1);
        IBlockState fluidPipe = MetaBlocks.LD_FLUID_PIPE.getDefaultState();
        world.setBlockState(beside, fluidPipe, 3);
        MetaBlocks.LD_FLUID_PIPE.onBlockPlacedBy(world, beside, fluidPipe, null, ItemStack.EMPTY);

        breakPipe(at(30));

        assertEquals(30, network(0).getTotalSize());
        assertNotSame(network(20), LongDistanceNetwork.get(world, beside));
        assertEquals(1, LongDistanceNetwork.get(world, beside).getTotalSize());
    }

    @Test
    void theRecordIsSavedWithTheEndThatIsNotLoadedAndReadAsItWas() {
        assertSame(out, in.getLink());
        unloadTheFarEnd();
        assertNull(in.getLink());

        LongDistanceNetwork.WorldData read = savedAndRead();

        LongDistanceNetwork network = read.getNetwork(at(30));
        assertNotNull(network);
        assertSame(network, read.getNetwork(at(PIPES + 1)));
        assertEquals(PIPES + 2, network.getTotalSize());
        assertEquals(2, network.getEndpointAmount());
        assertTrue(network.isEndpoint(at(PIPES + 1)));
        assertEquals(at(0), network.getActiveInput());
        assertEquals(at(PIPES + 1), network.getActiveOutput());
    }

    @Test
    void positionsFarAboveAndBelowAreSavedAsTheyAre() {
        BlockPos high = new BlockPos(3, 3000, 40);
        BlockPos low = new BlockPos(3, -2500, 40);
        placePipe(high);
        placePipe(low);
        // packed into one number the two would be read back at other heights
        assertFalse(high.equals(BlockPos.fromLong(high.toLong())));

        LongDistanceNetwork.WorldData read = savedAndRead();

        assertNotNull(read.getNetwork(high));
        assertNotNull(read.getNetwork(low));
        assertNotSame(read.getNetwork(high), read.getNetwork(low));
    }

    @Test
    void aRecordSavedTheOldWayIsStillRead() {
        NBTTagCompound net = new NBTTagCompound();
        net.setString("class", LDItemPipeType.INSTANCE.getName());
        net.setInteger("in", -1);
        net.setInteger("out", -1);
        NBTTagList pipes = new NBTTagList();
        for (int x = 0; x <= 3; x++) pipes.appendTag(new NBTTagLong(at(x).toLong()));
        net.setTag("pipes", pipes);
        NBTTagList ends = new NBTTagList();
        ends.appendTag(new NBTTagLong(at(0).toLong()));
        ends.appendTag(new NBTTagLong(at(3).toLong()));
        net.setTag("endpoints", ends);
        NBTTagList nets = new NBTTagList();
        nets.appendTag(net);
        NBTTagCompound saved = new NBTTagCompound();
        saved.setTag("nets", nets);

        LongDistanceNetwork.WorldData read = new LongDistanceNetwork.WorldData("read");
        read.readFromNBT(saved);

        LongDistanceNetwork network = read.getNetwork(at(2));
        assertNotNull(network);
        assertEquals(4, network.getTotalSize());
        assertEquals(2, network.getEndpointAmount());
        assertTrue(network.isEndpoint(at(3)));
    }

    @Test
    void theRecordIsMarkedForSavingWhenAPipeJoinsOrLeavesAndWhenTheEndsLink() {
        LongDistanceNetwork.WorldData record = LongDistanceNetwork.WorldData.get(world);
        record.setDirty(false);

        assertEquals(8, sent());
        assertTrue(record.isDirty(), "the two ends linked and the record was not marked");

        record.setDirty(false);
        assertEquals(8, sent());
        assertFalse(record.isDirty(), "nothing changed and the record was marked");

        placePipe(at(3).up());
        assertTrue(record.isDirty(), "a pipe joined and the record was not marked");

        record.setDirty(false);
        breakPipe(at(3).up());
        assertTrue(record.isDirty(), "a pipe left and the record was not marked");
    }

    @Test
    void aRecordThatWasJustReadIsNotMarkedForSaving() {
        assertFalse(savedAndRead().isDirty());
    }

    @Test
    void anEndTakenAwayInALoadedCubeLeavesTheNetwork() {
        ILDEndpoint linked = in.getLink();
        assertSame(out, linked);

        out.onRemoval();
        world.take(at(PIPES + 1));

        assertNull(in.getLink());
        assertEquals(1, network(0).getEndpointAmount());
        assertNull(network(PIPES + 1));
    }

    private LongDistanceNetwork.WorldData savedAndRead() {
        NBTTagCompound saved = LongDistanceNetwork.WorldData.get(world).writeToNBT(new NBTTagCompound());
        LongDistanceNetwork.WorldData read = new LongDistanceNetwork.WorldData("read");
        read.readFromNBT(saved);
        return read;
    }
}
