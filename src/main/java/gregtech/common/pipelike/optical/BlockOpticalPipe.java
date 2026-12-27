package gregtech.common.pipelike.optical;

import gregtech.api.capability.GregtechTileCapabilities;
import gregtech.api.look.PipeLookKeys;
import gregtech.api.look.PipeLookState;
import gregtech.api.pipenet.tile.IPipeTile;
import gregtech.api.pipenet.tile.TileEntityPipeBase;
import gregtech.api.unification.material.Material;
import gregtech.client.renderer.pipe.OpticalPipeRenderer;
import gregtech.client.renderer.pipe.PipeRenderer;
import gregtech.common.ConfigHolder;
import gregtech.common.pipelike.beam.BlockBeamPipe;
import gregtech.common.pipelike.optical.tile.TileEntityOpticalPipe;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.apache.commons.lang3.tuple.Pair;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class BlockOpticalPipe extends BlockBeamPipe<OpticalPipeType, OpticalPipeProperties> {

    public BlockOpticalPipe(@NotNull OpticalPipeType pipeType) {
        super(pipeType, OpticalPipeProperties.INSTANCE);
    }

    @Override
    @SideOnly(Side.CLIENT)
    protected Pair<TextureAtlasSprite, Integer> getParticleTexture(@NotNull World world, BlockPos blockPos) {
        return OpticalPipeRenderer.INSTANCE.getParticleTexture((TileEntityOpticalPipe) world.getTileEntity(blockPos));
    }

    @Override
    @SideOnly(Side.CLIENT)
    public PipeRenderer getPipeRenderer() {
        return OpticalPipeRenderer.INSTANCE;
    }

    @Override
    public Class<OpticalPipeType> getPipeTypeClass() {
        return OpticalPipeType.class;
    }

    @Override
    public TileEntityPipeBase<OpticalPipeType, OpticalPipeProperties> createNewTileEntity(boolean supportsTicking) {
        return new TileEntityOpticalPipe();
    }

    @Override
    public boolean canPipeConnectToBlock(
            IPipeTile<OpticalPipeType, OpticalPipeProperties> selfTile, EnumFacing side, @Nullable TileEntity tile) {
        if (tile == null) return false;
        if (tile.hasCapability(GregtechTileCapabilities.CAPABILITY_DATA_ACCESS, side.getOpposite())) return true;
        return tile.hasCapability(GregtechTileCapabilities.CABABILITY_COMPUTATION_PROVIDER, side.getOpposite());
    }

    /** The active overlay while the pipe carries data, unless animated cables are turned off. */
    @Override
    @SideOnly(Side.CLIENT)
    protected void describeLook(
            @NotNull IPipeTile<OpticalPipeType, OpticalPipeProperties> pipeTile, PipeLookState.@NotNull Look look) {
        boolean active = !ConfigHolder.client.preventAnimatedCables
                && pipeTile instanceof TileEntityOpticalPipe opticalPipe
                && opticalPipe.isActive();
        describe(active, pipeTile.getPaintingColor(), look);
    }

    @Override
    @SideOnly(Side.CLIENT)
    protected void describeItemLook(
            @NotNull ItemStack stack,
            @NotNull OpticalPipeType type,
            @Nullable Material material,
            PipeLookState.@NotNull Look look) {
        describe(false, -1, look);
    }

    private static void describe(boolean active, int paint, PipeLookState.Look look) {
        look.key(PipeLookKeys.optical(active)).colour(PipeLookState.COLOUR, pipeColour(null, paint));
    }
}
