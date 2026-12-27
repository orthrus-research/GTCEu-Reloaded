package gregtech.api.metatileentity.multiblock;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.GameStateExtension;
import gregtech.api.GregTechAPI;
import gregtech.api.block.VariantActiveBlock;
import gregtech.api.metatileentity.MetaTileEntityHolder;
import gregtech.api.util.BlockInfo;
import gregtech.api.util.world.DummySaveHandler;
import gregtech.api.util.world.DummyWorld;
import gregtech.common.metatileentities.MetaTileEntities;
import gregtech.common.metatileentities.multi.electric.MetaTileEntityElectricBlastFurnace;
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
 * A command or a structure placer sets a machine's block and then has the tile that stands there read the machine from
 * its data. The clients are shown the block first, with a holder that has no machine in it, so the machine has to
 * reach them before anything it says: a running blast furnace lights its coils once, as it starts.
 */
@ExtendWith(GameStateExtension.class)
class MachinePlacedFromSavedDataTest {

    private DummyWorld server;
    private int dimension;
    private BlockPos furnacePos;
    private NBTTagCompound saved;
    private final List<BlockPos> coils = new ArrayList<>();

    @BeforeEach
    void buildAroundTheController() {
        server = new DummyWorld();
        dimension = server.provider.getDimension();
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
        // a tile reads its position from its data too
        saved.setInteger("x", furnacePos.getX());
        saved.setInteger("y", furnacePos.getY());
        saved.setInteger("z", furnacePos.getZ());
        VariantActiveBlock.clearDimension(dimension);
    }

    @AfterEach
    void darken() {
        VariantActiveBlock.clearDimension(dimension);
    }

    @Test
    void aRunningFurnaceReadWhereItStandsLightsItsCoilsForAClientThatHasOnlyTheBlock() {
        MetaTileEntityHolder placed = new MetaTileEntityHolder();
        server.setTileEntity(furnacePos, placed);
        placed.readFromNBT(saved);
        placed.getMetaTileEntity().update();

        MultiblockControllerBase furnace = (MultiblockControllerBase) placed.getMetaTileEntity();
        assertTrue(furnace.isStructureFormed(), "the furnace forms on the server");
        assertTrue(furnace.isActive(), "and runs");
        assertTrue(lit(), "and its coils are lit there");
        SPacketUpdateTileEntity sent = placed.getUpdatePacket();
        assertNotNull(sent);

        // the lit blocks are kept per game, and this test is both sides of it
        VariantActiveBlock.clearDimension(dimension);
        MetaTileEntityHolder shown = new MetaTileEntityHolder();
        shown.setWorld(new ClientWorld(dimension));
        shown.setPos(furnacePos);
        shown.onDataPacket(null, sent);

        assertInstanceOf(MetaTileEntityElectricBlastFurnace.class, shown.getMetaTileEntity());
        assertTrue(((MultiblockControllerBase) shown.getMetaTileEntity()).isStructureFormed());
        assertTrue(lit(), "the coils are lit for the client");
    }

    @Test
    void aMachineThatLoadsQueuesNothing() {
        saved.setString("id", TileEntity.getKey(MetaTileEntityHolder.class).toString());
        TileEntity loaded = TileEntity.create(server, saved);

        assertInstanceOf(MetaTileEntityHolder.class, loaded);
        assertNotNull(((MetaTileEntityHolder) loaded).getMetaTileEntity());
        assertNull(loaded.getUpdatePacket(), "it is sent whole with its chunk");
    }

    private boolean lit() {
        return coils.stream().allMatch(pos -> VariantActiveBlock.isBlockActive(dimension, pos));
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
