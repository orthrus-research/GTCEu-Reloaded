package gregtech.api.configuration;

import static org.junit.jupiter.api.Assertions.*;

import dev.orthlib.minecraft.appearance.BlockAppearance;
import gregtech.api.GregTechAPI;
import gregtech.api.block.machines.BlockMachine;
import gregtech.api.capability.GregtechDataCodes;
import gregtech.api.cover.CoverDefinition;
import gregtech.api.cover.CoverHolder;
import gregtech.api.cover.ShownFaces;
import gregtech.api.metatileentity.MetaTileEntityHolder;
import gregtech.api.metatileentity.SimpleMachineMetaTileEntity;
import gregtech.api.metatileentity.SyncedTileEntityBase;
import gregtech.api.pipenet.block.BlockPipe;
import gregtech.api.recipes.RecipeMap;
import gregtech.api.recipes.RecipeMapBuilder;
import gregtech.api.recipes.builders.SimpleRecipeBuilder;
import gregtech.api.util.GTUtility;
import gregtech.common.covers.CoverFacade;
import gregtech.common.covers.CoverShutter;
import gregtech.common.items.behaviors.FacadeItem;
import gregtech.common.pipelike.optical.BlockOpticalPipe;
import gregtech.common.pipelike.optical.OpticalPipeType;
import gregtech.common.pipelike.optical.tile.TileEntityOpticalPipe;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.block.Block;
import net.minecraft.block.BlockColored;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.EnumDyeColor;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** What machines and pipes say they show on their sides, for connected textures. */
public class FacadeAppearanceTest {

    private static final BlockPos POS = new BlockPos(0, 64, 0);
    // set once the game's blocks exist
    private static IBlockState stone, red, blue;

    private static RecipeMap<SimpleRecipeBuilder> recipeMap;
    private static CoverDefinition facade, shutter;
    private static ConfigurationTestItems testItems;

    @BeforeAll
    static void bootstrap() {
        testItems = ConfigurationTestItems.setup();
        PipeFamilyTestSupport.bootstrap();
        stone = Blocks.STONE.getDefaultState();
        red = state(EnumDyeColor.RED);
        blue = state(EnumDyeColor.BLUE);
        facade = new CoverDefinition(
                GTUtility.gregtechId("facade_appearance_facade"), CoverFacade::new, new ItemStack(Items.STICK));
        shutter = new CoverDefinition(
                GTUtility.gregtechId("facade_appearance_shutter"), CoverShutter::new, new ItemStack(Items.STICK));
        // covers are sent and saved by their registry's ids; the bootstrap registers none
        GregTechAPI.COVER_REGISTRY.unfreeze();
        GregTechAPI.COVER_REGISTRY.register(30_000, facade.getResourceLocation(), facade);
        GregTechAPI.COVER_REGISTRY.freeze();
        recipeMap = new RecipeMapBuilder<>("facade_appearance_test", new SimpleRecipeBuilder())
                .itemInputs(1)
                .itemOutputs(1)
                .build();
    }

    @AfterAll
    static void restoreItems() {
        testItems.restore();
    }

    @Test
    void aMachineShowsAFacadeOnItsSideFromPlacementToRemoval() {
        ConfigurationTestWorld world = new ConfigurationTestWorld();
        followAFacade(world, new BlockMachine(), machine(world));
    }

    @Test
    void aPipeShowsAFacadeOnItsSideFromPlacementToRemoval() {
        ConfigurationTestWorld world = new ConfigurationTestWorld();
        TileEntityOpticalPipe pipe = pipe(world);
        followAFacade(world, pipe.getPipeBlock(), pipe.getCoverableImplementation());
    }

    private static void followAFacade(ConfigurationTestWorld world, Block block, CoverHolder covers) {
        assertShown(world, block, null, null);

        CoverFacade cover = addFacade(covers, EnumFacing.NORTH, EnumDyeColor.RED);
        assertShown(world, block, red, null);

        // another state of the same block, on the opposite side
        addFacade(covers, EnumFacing.SOUTH, EnumDyeColor.BLUE);
        assertShown(world, block, red, blue);

        // a cover that is no facade shows nothing
        covers.addCover(EnumFacing.UP, shutter.createCover(covers, EnumFacing.UP));
        assertShown(world, block, red, blue);

        cover.setFacadeStack(wool(EnumDyeColor.BLUE));
        assertShown(world, block, blue, blue);

        covers.removeCover(EnumFacing.SOUTH);
        assertShown(world, block, blue, null);
        covers.removeCover(EnumFacing.NORTH);
        assertShown(world, block, null, null);
    }

    @Test
    void aClientsMachineShowsWhatItIsSent() {
        ConfigurationTestWorld server = new ConfigurationTestWorld(), client = new ConfigurationTestWorld();
        SimpleMachineMetaTileEntity sent = machine(server), shown = machine(client);
        BlockMachine block = new BlockMachine();
        addFacade(sent, EnumFacing.NORTH, EnumDyeColor.RED);
        PacketBuffer data = buffer();
        sent.writeInitialSyncData(data);
        shown.receiveInitialSyncData(data);
        assertShown(client, block, red, null);

        changeStack((CoverFacade) shown.getCoverAtSide(EnumFacing.NORTH));
        assertShown(client, block, blue, null);

        shown.receiveCustomData(GregtechDataCodes.COVER_REMOVED_MTE, removed(EnumFacing.NORTH));
        assertShown(client, block, null, null);
    }

    @Test
    void aClientsPipeShowsWhatItIsSent() {
        ConfigurationTestWorld server = new ConfigurationTestWorld(), client = new ConfigurationTestWorld();
        TileEntityOpticalPipe sent = pipe(server), shown = pipe(client);
        addFacade(sent.getCoverableImplementation(), EnumFacing.NORTH, EnumDyeColor.RED);
        PacketBuffer data = buffer();
        sent.getCoverableImplementation().writeInitialSyncData(data);
        shown.getCoverableImplementation().readInitialSyncData(data);
        assertShown(client, shown.getPipeBlock(), red, null);

        changeStack((CoverFacade) shown.getCoverableImplementation().getCoverAtSide(EnumFacing.NORTH));
        assertShown(client, shown.getPipeBlock(), blue, null);

        shown.getCoverableImplementation()
                .readCustomData(GregtechDataCodes.COVER_REMOVED_PIPE, removed(EnumFacing.NORTH));
        assertShown(client, shown.getPipeBlock(), null, null);
    }

    @Test
    void aFacadePlacedByHandIsSentOnceAndShownWhenTheRedrawIsAskedFor() {
        ConfigurationTestWorld server = new ConfigurationTestWorld(), client = new ConfigurationTestWorld();
        SimpleMachineMetaTileEntity sent = machine(server);
        machine(client);
        followAPlacement(
                server,
                client,
                new BlockMachine(),
                sent,
                (MetaTileEntityHolder) server.getTileEntity(POS),
                (MetaTileEntityHolder) client.getTileEntity(POS));
    }

    @Test
    void aFacadePlacedByHandOnAPipeIsSentOnceAndShownWhenTheRedrawIsAskedFor() {
        ConfigurationTestWorld server = new ConfigurationTestWorld(), client = new ConfigurationTestWorld();
        TileEntityOpticalPipe sent = pipe(server), shown = pipe(client);
        followAPlacement(server, client, sent.getPipeBlock(), sent.getCoverableImplementation(), sent, shown);
    }

    /** Places a facade as a player's item does and takes it off again, on a server and on the client it is sent to. */
    private static void followAPlacement(
            ConfigurationTestWorld server,
            ConfigurationTestWorld client,
            Block block,
            CoverHolder covers,
            SyncedTileEntityBase sent,
            SyncedTileEntityBase shown) {
        List<IBlockState> drawn = new ArrayList<>();
        client.onRedraw = () -> drawn.add(
                BlockAppearance.shown(client, POS, block.getDefaultState(), EnumFacing.NORTH, POS.east(), stone));

        ItemStack item = new ItemStack(Items.STICK);
        FacadeItem.setFacadeStack(item, wool(EnumDyeColor.RED));
        CoverFacade cover = (CoverFacade) facade.createCover(covers, EnumFacing.NORTH);
        sent.getUpdatePacket(); // takes what setting the tile up queued
        cover.onAttachment(covers, EnumFacing.NORTH, null, item);
        assertNull(sent.getUpdatePacket(), "nothing is sent for a cover that is not there yet");
        covers.addCover(EnumFacing.NORTH, cover);
        assertShown(server, block, red, null);

        shown.onDataPacket(null, sent.getUpdatePacket());
        assertShown(client, block, red, null);
        assertSame(red, drawn.getLast());

        covers.removeCover(EnumFacing.NORTH);
        drawn.clear();
        shown.onDataPacket(null, sent.getUpdatePacket());
        assertShown(client, block, null, null);
        assertSame(block.getDefaultState(), drawn.getLast());
    }

    @Test
    void savedFacadesAreShownOnceLoaded() {
        ConfigurationTestWorld saved = new ConfigurationTestWorld(), loaded = new ConfigurationTestWorld();
        SimpleMachineMetaTileEntity machine = machine(saved);
        addFacade(machine, EnumFacing.NORTH, EnumDyeColor.RED);
        machine(loaded).readFromNBT(machine.writeToNBT(new NBTTagCompound()));
        assertShown(loaded, new BlockMachine(), red, null);

        TileEntityOpticalPipe pipe = pipe(saved), loadedPipe = pipe(loaded);
        addFacade(pipe.getCoverableImplementation(), EnumFacing.SOUTH, EnumDyeColor.BLUE);
        NBTTagCompound data = new NBTTagCompound();
        pipe.getCoverableImplementation().writeToNBT(data);
        loadedPipe.getCoverableImplementation().readFromNBT(data);
        assertShown(loaded, pipe.getPipeBlock(), null, blue);
    }

    @Test
    void aPipeThatTakesOverCoversShowsThem() {
        ConfigurationTestWorld world = new ConfigurationTestWorld();
        TileEntityOpticalPipe before = pipe(world);
        addFacade(before.getCoverableImplementation(), EnumFacing.NORTH, EnumDyeColor.RED);
        TileEntityOpticalPipe after = pipe(world);
        before.getCoverableImplementation().retainForReplacement(after.getCoverableImplementation());
        assertShown(world, after.getPipeBlock(), red, null);
    }

    @Test
    void aPublishedValueKeepsWhatItSaid() {
        ConfigurationTestWorld world = new ConfigurationTestWorld();
        SimpleMachineMetaTileEntity machine = machine(world);
        CoverFacade cover = addFacade(machine, EnumFacing.NORTH, EnumDyeColor.RED);
        ShownFaces first = ((MetaTileEntityHolder) world.getTileEntity(POS)).getShownFaces();
        cover.setFacadeStack(wool(EnumDyeColor.BLUE));
        assertSame(red, first.on(EnumFacing.NORTH, stone));
        machine.removeCover(EnumFacing.NORTH);
        assertSame(ShownFaces.NONE, ((MetaTileEntityHolder) world.getTileEntity(POS)).getShownFaces());
    }

    @Test
    void aBlockWhoseTileIsMissingOrAnothersShowsItself() {
        ConfigurationTestWorld world = new ConfigurationTestWorld();
        BlockPipe<?, ?> pipeBlock = pipe(new ConfigurationTestWorld()).getPipeBlock();
        assertShown(world, new BlockMachine(), null, null);
        assertShown(world, pipeBlock, null, null);
        addFacade(machine(world), EnumFacing.NORTH, EnumDyeColor.RED);
        assertShown(world, pipeBlock, null, null);
    }

    /** Asks for every side, as a caller does; {@code null} stands for the block's own state. */
    private static void assertShown(
            ConfigurationTestWorld world, Block block, @Nullable IBlockState north, @Nullable IBlockState south) {
        IBlockState stored = block.getDefaultState();
        for (EnumFacing side : EnumFacing.VALUES) {
            IBlockState shown = switch (side) {
                case NORTH -> north;
                case SOUTH -> south;
                default -> null;
            };
            assertSame(
                    shown == null ? stored : shown,
                    BlockAppearance.shown(world, POS, stored, side, POS.east(), stone),
                    side.getName());
        }
    }

    private static CoverFacade addFacade(CoverHolder covers, EnumFacing side, EnumDyeColor color) {
        CoverFacade cover = (CoverFacade) facade.createCover(covers, side);
        covers.addCover(side, cover);
        cover.setFacadeStack(wool(color));
        return cover;
    }

    /** The change of a facade as a client reads it. */
    private static void changeStack(CoverFacade cover) {
        PacketBuffer data = buffer();
        data.writeItemStack(wool(EnumDyeColor.BLUE));
        cover.readCustomData(GregtechDataCodes.UPDATE_FACADE_STACK, data);
    }

    private static PacketBuffer removed(EnumFacing side) {
        PacketBuffer data = buffer();
        data.writeByte(side.getIndex());
        return data;
    }

    private static PacketBuffer buffer() {
        return new PacketBuffer(Unpooled.buffer());
    }

    private static ItemStack wool(EnumDyeColor color) {
        return new ItemStack(Blocks.WOOL, 1, color.getMetadata());
    }

    private static IBlockState state(EnumDyeColor color) {
        return Blocks.WOOL.getDefaultState().withProperty(BlockColored.COLOR, color);
    }

    private static SimpleMachineMetaTileEntity machine(ConfigurationTestWorld world) {
        SimpleMachineMetaTileEntity machine = new SimpleMachineMetaTileEntity(
                GTUtility.gregtechId("facade_appearance_machine"), recipeMap, null, 1, true);
        MetaTileEntityHolder holder = new MetaTileEntityHolder() {

            {
                setRawMetaTileEntity(machine);
            }
        };
        world.put(POS, holder, Blocks.AIR.getDefaultState());
        return machine;
    }

    private static TileEntityOpticalPipe pipe(ConfigurationTestWorld world) {
        BlockOpticalPipe block = new BlockOpticalPipe(OpticalPipeType.NORMAL);
        block.setRegistryName("gregtech", "facade_appearance_optical");
        TileEntityOpticalPipe pipe = new TileEntityOpticalPipe();
        world.put(POS, pipe, block.getDefaultState());
        pipe.setPipeData(block, OpticalPipeType.NORMAL);
        return pipe;
    }
}
