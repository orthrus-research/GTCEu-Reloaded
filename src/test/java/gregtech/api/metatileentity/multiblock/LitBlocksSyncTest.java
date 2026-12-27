package gregtech.api.metatileentity.multiblock;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.GameStateExtension;
import gregtech.api.GregTechAPI;
import gregtech.api.block.VariantActiveBlock;
import gregtech.api.metatileentity.MetaTileEntityHolder;
import gregtech.api.sound.ISoundManager;
import gregtech.api.util.BlockInfo;
import gregtech.api.util.world.DummySaveHandler;
import gregtech.api.util.world.DummyWorld;
import gregtech.common.metatileentities.MetaTileEntities;
import gregtech.common.metatileentities.multi.electric.MetaTileEntityElectricBlastFurnace;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.play.server.SPacketUpdateTileEntity;
import net.minecraft.profiler.Profiler;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameType;
import net.minecraft.world.World;
import net.minecraft.world.WorldProviderSurface;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraft.world.storage.WorldInfo;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * What a client shows of the blocks a multiblock lights as it meets the machine, loses sight of it and sees it go. The
 * lit blocks are kept per game and this test is both sides of it, so they are cleared between the server and the client.
 */
@ExtendWith(GameStateExtension.class)
class LitBlocksSyncTest {

    private int dimension;
    private BlockPos furnacePos;
    private MetaTileEntityHolder placed;
    private World client;
    private ISoundManager soundsBefore;
    private final List<BlockPos> coils = new ArrayList<>();

    @BeforeEach
    void runAFurnaceThatEveryClientKnows() {
        soundsBefore = GregTechAPI.soundManager;
        GregTechAPI.soundManager = silence();
        DummyWorld server = new DummyWorld();
        dimension = server.provider.getDimension();
        VariantActiveBlock.clearDimension(dimension);
        NBTTagCompound saved = null;
        BlockInfo[][][] blocks = MetaTileEntities.ELECTRIC_BLAST_FURNACE
                .getMatchingShapes()
                .get(0)
                .getBlocks();
        for (int x = 0; x < blocks.length; x++) {
            for (int y = 0; y < blocks[x].length; y++) {
                for (int z = 0; z < blocks[x][y].length; z++) {
                    BlockInfo block = blocks[x][y][z];
                    if (block == null || block.getBlockState().getBlock() == Blocks.AIR) continue;
                    BlockPos pos = new BlockPos(x, y, z);
                    block.apply(server, pos);
                    if (GregTechAPI.HEATING_COILS.containsKey(block.getBlockState())) coils.add(pos);
                    if (block.getTileEntity() instanceof MetaTileEntityHolder holder
                            && holder.getMetaTileEntity() instanceof MetaTileEntityElectricBlastFurnace furnace) {
                        furnacePos = pos;
                        saved = running(furnace);
                    }
                }
            }
        }
        assertEquals(16, coils.size());
        saved.setInteger("x", furnacePos.getX());
        saved.setInteger("y", furnacePos.getY());
        saved.setInteger("z", furnacePos.getZ());
        placed = new MetaTileEntityHolder();
        server.setTileEntity(furnacePos, placed);
        placed.readFromNBT(saved);
        placed.getMetaTileEntity().update();
        assertTrue(furnace().isActive(), "the furnace runs");
        assertTrue(allLit(), "and its coils are lit on the server");
        placed.getUpdatePacket();
        client = new ClientWorld(dimension);
        VariantActiveBlock.clearDimension(dimension);
    }

    @AfterEach
    void darken() {
        GregTechAPI.soundManager = soundsBefore;
        VariantActiveBlock.clearDimension(dimension);
    }

    @Test
    void aClientThatMeetsARunningFurnaceIsToldOfItsCoils() {
        MetaTileEntityHolder shown = meet(furnacePos);

        assertTrue(allLit(), "the coils are lit for the client");
        assertTrue(
                ((MultiblockWithDisplayBase) shown.getMetaTileEntity()).lastActive, "and it knows the furnace works");
    }

    @Test
    void aFurnaceIsToldOfOnceForEachTimeItIsSent() {
        meet(furnacePos);

        furnace().update();
        assertNull(placed.getUpdatePacket());
    }

    @Test
    void theCoilsGoDarkWhenTheClientsControllerIsRemoved() {
        MetaTileEntityHolder shown = meetAndSeeStart(furnacePos);

        shown.invalidate();
        assertTrue(allDark());
    }

    @Test
    void theCoilsOfAFurnaceThatStoppedOutOfSightAreDarkOnReturn() {
        MetaTileEntityHolder shown = meetAndSeeStart(furnacePos);
        shown.onChunkUnload();
        assertTrue(allDark(), "out of sight");

        furnace().invalidateStructure();
        placed.getUpdatePacket();
        VariantActiveBlock.clearDimension(dimension);
        shown = meet(furnacePos);
        assertTrue(allDark(), "on return");
    }

    @Test
    void aFurnaceSentAgainInPlaceStartsDark() {
        MetaTileEntityHolder shown = meet(furnacePos);

        shown.handleUpdateTag(placed.getUpdateTag());
        assertTrue(allDark());
        furnace().update();
        shown.onDataPacket(null, placed.getUpdatePacket());
        assertTrue(allLit());
    }

    @Test
    void aTileUnloadedLateLeavesTheOneThatCameAfterItAlone() {
        MetaTileEntityHolder before = meet(furnacePos);
        meet(furnacePos);

        before.onChunkUnload();
        assertTrue(allLit());
    }

    @Test
    void sharedCoilsStayLitUntilNeitherFurnaceRuns() {
        MetaTileEntityHolder one = meetAndSeeStart(furnacePos);
        MetaTileEntityHolder other = meetAndSeeStart(furnacePos.up(10));

        furnace().invalidateStructure();
        SPacketUpdateTileEntity stopped = placed.getUpdatePacket();
        assertNotNull(stopped);
        // on the client's side again: what the server's own copy says of the coils is not the client's
        coils.forEach(pos -> VariantActiveBlock.setBlockActive(dimension, pos, true));
        one.onDataPacket(null, stopped);
        assertTrue(allLit(), "the other still runs");

        other.invalidate();
        assertTrue(allDark(), "neither runs");
    }

    /** A client's tile at {@code pos}, sent the furnace as it now is with its part of the world, and what follows. */
    private MetaTileEntityHolder meet(BlockPos pos) {
        NBTTagCompound whole = placed.getUpdateTag();
        furnace().update();
        SPacketUpdateTileEntity after = placed.getUpdatePacket();
        VariantActiveBlock.clearDimension(dimension);

        MetaTileEntityHolder shown = new MetaTileEntityHolder();
        shown.setWorld(client);
        shown.setPos(pos);
        whole.setInteger("x", pos.getX());
        whole.setInteger("y", pos.getY());
        whole.setInteger("z", pos.getZ());
        shown.handleUpdateTag(whole);
        if (after != null) shown.onDataPacket(null, after);
        return shown;
    }

    /** The same for a client that is there as the furnace starts. */
    private MetaTileEntityHolder meetAndSeeStart(BlockPos pos) {
        MetaTileEntityHolder shown = meet(pos);
        furnace().replaceVariantBlocksActive(true);
        SPacketUpdateTileEntity started = placed.getUpdatePacket();
        VariantActiveBlock.clearDimension(dimension);
        shown.onDataPacket(null, started);
        assertTrue(allLit(), "the client saw it start");
        return shown;
    }

    private MultiblockWithDisplayBase furnace() {
        return (MultiblockWithDisplayBase) placed.getMetaTileEntity();
    }

    private boolean allLit() {
        return coils.stream().allMatch(pos -> VariantActiveBlock.isBlockActive(dimension, pos));
    }

    private boolean allDark() {
        return coils.stream().noneMatch(pos -> VariantActiveBlock.isBlockActive(dimension, pos));
    }

    private static NBTTagCompound running(MetaTileEntityElectricBlastFurnace furnace) {
        NBTTagCompound recipe = furnace.getRecipeMapWorkable().serializeNBT();
        recipe.setBoolean("WorkEnabled", true);
        recipe.setBoolean("CanRecipeProgress", true);
        recipe.setInteger("Progress", 40);
        recipe.setInteger("MaxProgress", 100);
        recipe.setLong("RecipeEUt", 120);
        furnace.getRecipeMapWorkable().deserializeNBT(recipe);
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString("MetaId", furnace.metaTileEntityId.toString());
        tag.setTag("MetaTileEntity", furnace.writeToNBT(new NBTTagCompound()));
        return tag;
    }

    /** A client's machine stops its sound as it goes. */
    private static ISoundManager silence() {
        return (ISoundManager) Proxy.newProxyInstance(
                ISoundManager.class.getClassLoader(),
                new Class<?>[] {ISoundManager.class},
                (proxy, method, args) -> null);
    }

    /** What a client has of the world here: the dimension, and no blocks. */
    private static final class ClientWorld extends World {

        ClientWorld(int dimension) {
            super(
                    new DummySaveHandler(),
                    new WorldInfo(
                            new WorldSettings(1L, GameType.SURVIVAL, true, false, WorldType.DEFAULT), "DummyClient"),
                    new WorldProviderSurface(),
                    new Profiler(),
                    true);
            provider.setWorld(this);
            provider.setDimension(dimension);
        }

        @Override
        public IBlockState getBlockState(@NotNull BlockPos pos) {
            return Blocks.AIR.getDefaultState();
        }

        @Override
        public TileEntity getTileEntity(@NotNull BlockPos pos) {
            return null;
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
}
