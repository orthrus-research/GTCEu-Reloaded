package com.example.gtaddon.pipes;

import gregtech.api.look.PipeLookKeys;
import gregtech.api.look.PipeLookState;
import gregtech.api.pipenet.block.material.BlockMaterialPipe;
import gregtech.api.pipenet.block.material.TileEntityMaterialPipeBase;
import gregtech.api.pipenet.tile.IPipeTile;
import gregtech.api.pipenet.tile.TileEntityPipeBase;
import gregtech.api.unification.material.Material;
import gregtech.api.unification.material.properties.FluidPipeProperties;
import gregtech.api.unification.material.registry.MaterialRegistry;
import gregtech.client.renderer.pipe.FluidPipeRenderer;
import gregtech.client.renderer.pipe.PipeRenderer;
import gregtech.common.pipelike.fluidpipe.FluidPipeType;

import net.minecraft.block.Block;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.fluids.capability.CapabilityFluidHandler;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import org.apache.commons.lang3.tuple.Pair;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The block of the routed fluid pipes. It says which pipes of its own family join and which blocks a pipe opens a
 * face to; whether a pipe of another family is joined is not asked here but of the two tiles, by
 * {@link IPipeTile#joinsOtherFamily}. It says what a placed pipe and its item look like, which GregTech's pipe models
 * draw.
 */
public class BlockRoutedFluidPipe extends BlockMaterialPipe<RoutedFluidPipeType, FluidPipeProperties> {

    public BlockRoutedFluidPipe(RoutedFluidPipeType pipeType, MaterialRegistry registry) {
        super(pipeType, registry);
    }

    @Override
    public Class<RoutedFluidPipeType> getPipeTypeClass() {
        return RoutedFluidPipeType.class;
    }

    @Override
    public TileEntityPipeBase<RoutedFluidPipeType, FluidPipeProperties> createNewTileEntity(boolean supportsTicking) {
        return new TileRoutedFluidPipe();
    }

    @Override
    public boolean canPipesConnect(
            IPipeTile<RoutedFluidPipeType, FluidPipeProperties> selfTile,
            EnumFacing side,
            IPipeTile<RoutedFluidPipeType, FluidPipeProperties> sideTile) {
        return selfTile instanceof TileRoutedFluidPipe && sideTile instanceof TileRoutedFluidPipe;
    }

    @Override
    public boolean canPipeConnectToBlock(
            IPipeTile<RoutedFluidPipeType, FluidPipeProperties> selfTile, EnumFacing side, TileEntity tile) {
        return tile != null
                && tile.getCapability(CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY, side.getOpposite()) != null;
    }

    @Override
    public boolean isHoldingPipe(EntityPlayer player) {
        return player != null
                && Block.getBlockFromItem(player.getHeldItemMainhand().getItem()) instanceof BlockRoutedFluidPipe;
    }

    @SideOnly(Side.CLIENT)
    @NotNull
    @Override
    public PipeRenderer getPipeRenderer() {
        return FluidPipeRenderer.INSTANCE;
    }

    @Override
    @SideOnly(Side.CLIENT)
    protected void describeLook(
            IPipeTile<RoutedFluidPipeType, FluidPipeProperties> pipeTile, @NotNull PipeLookState.Look look) {
        if (pipeTile instanceof TileEntityMaterialPipeBase<?, ?> tile && tile.getPipeMaterial() != null) {
            describe(tile.getPipeMaterial(), pipeTile.getPaintingColor(), look);
        }
    }

    @Override
    @SideOnly(Side.CLIENT)
    protected void describeItemLook(ItemStack stack, RoutedFluidPipeType type, @Nullable Material material,
                                    @NotNull PipeLookState.Look look) {
        if (material != null) {
            describe(material, -1, look);
        }
    }

    /** These pipes look like GregTech's normal fluid pipes, which are as thick; a paint of -1 is none. */
    @SideOnly(Side.CLIENT)
    private static void describe(Material material, int paint, PipeLookState.Look look) {
        look.key(PipeLookKeys.fluid(FluidPipeType.NORMAL.getName(), false))
                .colour(PipeLookState.COLOUR, pipeColour(material, paint));
    }

    @Override
    @SideOnly(Side.CLIENT)
    protected Pair<TextureAtlasSprite, Integer> getParticleTexture(World world, BlockPos blockPos) {
        return FluidPipeRenderer.INSTANCE.getParticleTexture((IPipeTile<?, ?>) world.getTileEntity(blockPos));
    }
}
