package gregtech.common.pipelike.fluidpipe;

import com.google.common.annotations.VisibleForTesting;
import gregtech.api.items.toolitem.ToolClasses;
import gregtech.api.look.PipeLookKeys;
import gregtech.api.look.PipeLookState;
import gregtech.api.pipenet.block.material.BlockMaterialPipe;
import gregtech.api.pipenet.block.material.TileEntityMaterialPipeBase;
import gregtech.api.pipenet.tile.IPipeTile;
import gregtech.api.pipenet.tile.TileEntityPipeBase;
import gregtech.api.recipes.ModHandler;
import gregtech.api.unification.material.Material;
import gregtech.api.unification.material.properties.FluidPipeProperties;
import gregtech.api.unification.material.registry.MaterialRegistry;
import gregtech.api.util.EntityDamageUtil;
import gregtech.api.util.GTLog;
import gregtech.client.renderer.pipe.FluidPipeRenderer;
import gregtech.client.renderer.pipe.PipeRenderer;
import gregtech.common.creativetab.GTCreativeTabs;
import gregtech.common.pipelike.fluidpipe.tile.TileEntityFluidPipe;
import gregtech.common.pipelike.fluidpipe.tile.TileEntityFluidPipeTickable;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTBase;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.fluids.FluidTank;
import net.minecraftforge.fluids.capability.CapabilityFluidHandler;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.apache.commons.lang3.tuple.Pair;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class BlockFluidPipe extends BlockMaterialPipe<FluidPipeType, FluidPipeProperties> {

    public BlockFluidPipe(FluidPipeType pipeType, MaterialRegistry registry) {
        super(pipeType, registry);
        setCreativeTab(GTCreativeTabs.TAB_GREGTECH_PIPES);
        setHarvestLevel(ToolClasses.WRENCH, 1);
    }

    @Override
    public Class<FluidPipeType> getPipeTypeClass() {
        return FluidPipeType.class;
    }

    @SideOnly(Side.CLIENT)
    @NotNull
    @Override
    public PipeRenderer getPipeRenderer() {
        return FluidPipeRenderer.INSTANCE;
    }

    @Override
    public void breakBlock(@NotNull World worldIn, @NotNull BlockPos pos, @NotNull IBlockState state) {
        if (!worldIn.isRemote) warnUnresolvedTransferOnRemoval(worldIn, pos, worldIn.getTileEntity(pos));
        super.breakBlock(worldIn, pos, state);
        // TODO insert to neighbours
    }

    /**
     * Logs the uncertain transfer record of a pipe that is being removed.
     *
     * @return the logged record, or null if the tile has none
     */
    @VisibleForTesting
    @Nullable
    public static NBTBase warnUnresolvedTransferOnRemoval(
            @NotNull World world, @NotNull BlockPos pos, @Nullable TileEntity tile) {
        if (!(tile instanceof TileEntityFluidPipeTickable pipe)) return null;
        NBTBase record = pipe.getUncertainFluidTransfer();
        if (record != null) {
            GTLog.logger.warn(
                    "Removing fluid pipe with an unresolved transfer at dimension {} position {}: {}",
                    world.provider.getDimension(),
                    pos,
                    record);
        }
        return record;
    }

    @Override
    public boolean canPipesConnect(
            IPipeTile<FluidPipeType, FluidPipeProperties> selfTile,
            EnumFacing side,
            IPipeTile<FluidPipeType, FluidPipeProperties> sideTile) {
        return selfTile instanceof TileEntityFluidPipe && sideTile instanceof TileEntityFluidPipe;
    }

    @Override
    public boolean canPipeConnectToBlock(
            IPipeTile<FluidPipeType, FluidPipeProperties> selfTile, EnumFacing side, TileEntity tile) {
        return tile != null
                && tile.getCapability(CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY, side.getOpposite()) != null;
    }

    @Override
    public boolean isHoldingPipe(EntityPlayer player) {
        if (player == null) {
            return false;
        }
        ItemStack stack = player.getHeldItemMainhand();
        return !stack.isEmpty() && stack.getItem() instanceof ItemBlockFluidPipe;
    }

    @Override
    public void onEntityCollision(
            @NotNull World worldIn, @NotNull BlockPos pos, @NotNull IBlockState state, @NotNull Entity entityIn) {
        super.onEntityCollision(worldIn, pos, state, entityIn);
        if (worldIn.isRemote) return;
        IPipeTile<FluidPipeType, FluidPipeProperties> pipeTile = getPipeTileEntity(worldIn, pos);
        if (pipeTile == null) return;
        TileEntityFluidPipe pipe = (TileEntityFluidPipe) pipeTile;
        if (pipe instanceof TileEntityFluidPipeTickable
                && pipe.getFrameMaterial() == null
                && ((TileEntityFluidPipeTickable) pipe).getOffsetTimer() % 10 == 0) {
            if (entityIn instanceof EntityLivingBase) {
                if (((TileEntityFluidPipeTickable) pipe).getFluidTanks().length > 1) {
                    // apply temperature damage for the hottest and coldest pipe (multi fluid pipes)
                    int maxTemperature = Integer.MIN_VALUE;
                    int minTemperature = Integer.MAX_VALUE;
                    for (FluidTank tank : ((TileEntityFluidPipeTickable) pipe).getFluidTanks()) {
                        if (tank.getFluid() != null && tank.getFluid().amount > 0) {
                            maxTemperature = Math.max(
                                    maxTemperature, tank.getFluid().getFluid().getTemperature(tank.getFluid()));
                            minTemperature = Math.min(
                                    minTemperature, tank.getFluid().getFluid().getTemperature(tank.getFluid()));
                        }
                    }
                    if (maxTemperature != Integer.MIN_VALUE) {
                        EntityDamageUtil.applyTemperatureDamage((EntityLivingBase) entityIn, maxTemperature, 1.0F, 5);
                    }
                    if (minTemperature != Integer.MAX_VALUE) {
                        EntityDamageUtil.applyTemperatureDamage((EntityLivingBase) entityIn, minTemperature, 1.0F, 5);
                    }
                } else {
                    FluidTank tank = ((TileEntityFluidPipeTickable) pipe).getFluidTanks()[0];
                    if (tank.getFluid() != null && tank.getFluid().amount > 0) {
                        // Apply temperature damage for the pipe (single fluid pipes)
                        EntityDamageUtil.applyTemperatureDamage(
                                (EntityLivingBase) entityIn,
                                tank.getFluid().getFluid().getTemperature(),
                                1.0F,
                                5);
                    }
                }
            }
        }
    }

    @Override
    public TileEntityPipeBase<FluidPipeType, FluidPipeProperties> createNewTileEntity(boolean supportsTicking) {
        return new TileEntityFluidPipeTickable(); // fluid pipes are always ticking
    }

    /** Open ends by type, of wood for a wooden pipe; faces in the pipe's paint or its material's colour. */
    @Override
    @SideOnly(Side.CLIENT)
    protected void describeLook(
            @NotNull IPipeTile<FluidPipeType, FluidPipeProperties> pipeTile, PipeLookState.@NotNull Look look) {
        Material material = pipeTile instanceof TileEntityMaterialPipeBase<?, ?> materialPipe
                ? materialPipe.getPipeMaterial()
                : null;
        if (material == null) return;
        describe(pipeTile.getPipeType(), material, pipeTile.getPaintingColor(), look);
    }

    @Override
    @SideOnly(Side.CLIENT)
    protected void describeItemLook(
            @NotNull ItemStack stack,
            @NotNull FluidPipeType type,
            @Nullable Material material,
            PipeLookState.@NotNull Look look) {
        if (material == null) return;
        describe(type, material, -1, look);
    }

    private static void describe(FluidPipeType type, Material material, int paint, PipeLookState.Look look) {
        look.key(PipeLookKeys.fluid(type.name, ModHandler.isMaterialWood(material)))
                .colour(PipeLookState.COLOUR, pipeColour(material, paint));
    }

    @Override
    @SideOnly(Side.CLIENT)
    protected Pair<TextureAtlasSprite, Integer> getParticleTexture(World world, BlockPos blockPos) {
        return FluidPipeRenderer.INSTANCE.getParticleTexture((IPipeTile<?, ?>) world.getTileEntity(blockPos));
    }
}
