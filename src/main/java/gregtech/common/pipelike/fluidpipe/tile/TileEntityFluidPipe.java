package gregtech.common.pipelike.fluidpipe.tile;

import gregtech.api.GTValues;
import gregtech.api.configuration.ConfigurationAdapter;
import gregtech.api.configuration.PipeConfigurationAdapter;
import gregtech.api.pipenet.block.material.TileEntityMaterialPipeBase;
import gregtech.api.unification.material.properties.FluidPipeProperties;
import gregtech.common.pipelike.fluidpipe.FluidPipeType;
import gregtech.common.pipelike.fluidpipe.net.FluidPipeNet;
import gregtech.common.pipelike.fluidpipe.net.WorldFluidPipeNet;
import java.lang.ref.WeakReference;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumParticleTypes;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;

public class TileEntityFluidPipe extends TileEntityMaterialPipeBase<FluidPipeType, FluidPipeProperties> {

    public static final int FREQUENCY = 5;
    private WeakReference<FluidPipeNet> currentPipeNet = new WeakReference<>(null);

    /**
     * Copies this pipe's connections with the configuration card. Subclasses inherit it, including the ticking form;
     * one that changes how connections open or close overrides this to return null.
     */
    @Override
    public ConfigurationAdapter getConfigurationAdapter() {
        return new PipeConfigurationAdapter(this, "gregtech:fluid_pipe/1");
    }

    @Override
    public Class<FluidPipeType> getPipeTypeClass() {
        return FluidPipeType.class;
    }

    @Override
    public boolean supportsTicking() {
        return false;
    }

    /** Fluid goes from each pipe's tanks to the pipes and tanks beside it, so no route is ever asked for. */
    @Override
    protected boolean joinsGraph() {
        return false;
    }

    public int getCapacityPerTank() {
        return getNodeData().getThroughput() * 20;
    }

    @Override
    protected void recoverPipeNetOnLoad(World loadedWorld, BlockPos loadedPos) {
        if (loadedWorld == null
                || loadedWorld.isRemote
                || getWorld() != loadedWorld
                || isInvalid()
                || !getPos().equals(loadedPos)
                || !loadedWorld.isBlockLoaded(loadedPos)
                || loadedWorld.getTileEntity(loadedPos) != this
                || getPipeBlock() == null) {
            return;
        }
        super.recoverPipeNetOnLoad(loadedWorld, loadedPos);
        FluidPipeNet net = getFluidPipeNet();
        if (net != null) net.synchronizeNodeAttributes(loadedPos, getNodeData());
    }

    public FluidPipeNet getFluidPipeNet() {
        if (world == null || world.isRemote) return null;
        FluidPipeNet currentPipeNet = this.currentPipeNet.get();
        if (currentPipeNet != null && currentPipeNet.isValid() && currentPipeNet.containsNode(getPipePos()))
            return currentPipeNet; // if current net is valid and does contain position, return it
        WorldFluidPipeNet worldFluidPipeNet = (WorldFluidPipeNet) getPipeBlock().getWorldPipeNet(getPipeWorld());
        currentPipeNet = worldFluidPipeNet.getNetFromPos(getPipePos());
        if (currentPipeNet != null) {
            this.currentPipeNet = new WeakReference<>(currentPipeNet);
        }
        return currentPipeNet;
    }

    public static void setNeighboursToFire(World world, BlockPos selfPos) {
        for (EnumFacing side : EnumFacing.VALUES) {
            if (!GTValues.RNG.nextBoolean()) continue;
            BlockPos blockPos = selfPos.offset(side);
            IBlockState blockState = world.getBlockState(blockPos);
            if (blockState.getBlock().isAir(blockState, world, blockPos)
                    || blockState.getBlock().isFlammable(world, blockPos, side.getOpposite())) {
                world.setBlockState(blockPos, Blocks.FIRE.getDefaultState());
            }
        }
    }

    public static void spawnParticles(
            World worldIn, BlockPos pos, EnumFacing direction, EnumParticleTypes particleType, int particleCount) {
        if (worldIn instanceof WorldServer) {
            ((WorldServer) worldIn)
                    .spawnParticle(
                            particleType,
                            pos.getX() + 0.5,
                            pos.getY() + 0.5,
                            pos.getZ() + 0.5,
                            particleCount,
                            direction.getXOffset() * 0.2 + GTValues.RNG.nextDouble() * 0.1,
                            direction.getYOffset() * 0.2 + GTValues.RNG.nextDouble() * 0.1,
                            direction.getZOffset() * 0.2 + GTValues.RNG.nextDouble() * 0.1,
                            0.1);
        }
    }
}
