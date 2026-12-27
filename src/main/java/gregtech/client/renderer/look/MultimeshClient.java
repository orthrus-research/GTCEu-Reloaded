package gregtech.client.renderer.look;

import dev.orthlib.api.mesh.PartLayer;
import gregtech.api.block.IMultimeshBlock;
import gregtech.api.block.machines.BlockMachine;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.interfaces.IGregTechTileEntity;
import gregtech.api.metatileentity.multiblock.IMultiblockPart;
import gregtech.api.util.Mods;
import gregtech.api.util.world.LoadedWorld;
import gregtech.client.renderer.EmissiveLayer;
import gregtech.integration.cubicchunks.CubeSnapshots;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.ChunkCache;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import net.minecraftforge.common.property.ExtendedBlockState;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.Nullable;

/** The running client. */
@SideOnly(Side.CLIENT)
final class MultimeshClient implements MultimeshGame {

    /** Facades, previews and other mods' views have their own classes, and none of them draws a slice. */
    @Override
    public boolean owns(IBlockAccess world) {
        if (world instanceof ChunkCache cache) world = cache.world;
        if (world instanceof World) return world == Minecraft.getMinecraft().world;
        return Mods.CubicChunks.isModLoaded() && CubeSnapshots.isSnapshot(world);
    }

    @Override
    @Nullable
    public String refusal(MultimeshCell cell, IBlockState state) {
        BlockStateContainer container = state.getBlock().getBlockState();
        if (!(container instanceof ExtendedBlockState extended)
                || !extended.getUnlistedProperties().contains(IMultimeshBlock.SLICE)) {
            return "its states cannot hold a slice";
        }
        boolean opaque = state.isOpaqueCube();
        if (cell.kind == MultimeshPiece.CellKind.OPEN) {
            if (opaque) return "the cell is open and the block is opaque";
        } else if (!opaque || !state.isFullCube()) {
            return "the cell is closed and the block is no full opaque cube";
        }
        if (!MultimeshModels.wraps(state)) return "it has no block model to draw from";
        for (MultimeshCatalog.Part part : cell.parts) {
            if (part.casing()) continue;
            boolean drawn = switch (part.layer()) {
                case PartLayer.Game game ->
                    state.getBlock()
                            .canRenderInLayer(
                                    state, BlockRenderLayer.valueOf(game.layer().name()));
                case PartLayer.Declared declared -> EmissiveLayer.isMember(state);
            };
            if (!drawn) return "it is not drawn in the layer " + part.layer();
        }
        return null;
    }

    @Override
    @Nullable
    public MultimeshCasings casings(IBlockState state) {
        return Minecraft.getMinecraft().getBlockRendererDispatcher().getModelForState(state)
                        instanceof MultimeshCellModel model
                ? model.casings()
                : null;
    }

    @Override
    @Nullable
    public IBlockState loaded(BlockPos pos) {
        WorldClient world = Minecraft.getMinecraft().world;
        return world != null && world.isBlockLoaded(pos, false) ? world.getBlockState(pos) : null;
    }

    @Override
    public boolean part(BlockPos pos) {
        return isPart(Minecraft.getMinecraft().world, pos);
    }

    @Override
    public boolean arriving(BlockPos pos) {
        return isArriving(Minecraft.getMinecraft().world, pos);
    }

    /** @return the machine at a position, or {@code null} for none and for one that is still on its way */
    @Nullable
    private static MetaTileEntity machine(World world, BlockPos pos) {
        return LoadedWorld.getTile(world, pos) instanceof IGregTechTileEntity tile ? tile.getMetaTileEntity() : null;
    }

    static boolean isPart(World world, BlockPos pos) {
        return machine(world, pos) instanceof IMultiblockPart;
    }

    static boolean isArriving(World world, BlockPos pos) {
        return world.getBlockState(pos).getBlock() instanceof BlockMachine && machine(world, pos) == null;
    }

    @Override
    public void rebuild(int x, int y, int z) {
        WorldClient world = Minecraft.getMinecraft().world;
        if (world == null) return;
        // the game adds a block on every side
        int minX = (x << 4) + 1;
        int minY = (y << 4) + 1;
        int minZ = (z << 4) + 1;
        world.markBlockRangeForRenderUpdate(minX, minY, minZ, minX + 13, minY + 13, minZ + 13);
    }
}
