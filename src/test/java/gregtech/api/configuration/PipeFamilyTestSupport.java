package gregtech.api.configuration;

import gregtech.Bootstrap;
import gregtech.api.unification.material.Materials;
import gregtech.api.unification.material.properties.FluidPipeProperties;
import gregtech.api.unification.material.properties.WireProperties;
import gregtech.common.pipelike.cable.BlockCable;
import gregtech.common.pipelike.cable.Insulation;
import gregtech.common.pipelike.cable.tile.TileEntityCable;
import gregtech.common.pipelike.fluidpipe.BlockFluidPipe;
import gregtech.common.pipelike.fluidpipe.FluidPipeType;
import gregtech.common.pipelike.laser.BlockLaserPipe;
import gregtech.common.pipelike.laser.LaserPipeType;
import gregtech.common.pipelike.laser.tile.TileEntityLaserPipe;
import gregtech.common.pipelike.optical.BlockOpticalPipe;
import gregtech.common.pipelike.optical.OpticalPipeType;
import gregtech.common.pipelike.optical.tile.TileEntityOpticalPipe;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;

final class PipeFamilyTestSupport {

    private static boolean initialized;
    private static BlockCable cableBlock;
    private static BlockOpticalPipe opticalBlock;
    private static BlockLaserPipe laserBlock;
    private static BlockFluidPipe fluidBlock;

    private PipeFamilyTestSupport() {}

    static void bootstrap() {
        Bootstrap.perform();
        if (initialized) return;
        cableBlock = new BlockCable(Insulation.CABLE_SINGLE, Materials.Copper.getRegistry());
        cableBlock.addPipeMaterial(Materials.Copper, new WireProperties(128, 16, 1));
        // optical and laser pipes are named and registered as in the game, so their tiles can be saved
        opticalBlock = new BlockOpticalPipe(OpticalPipeType.NORMAL);
        opticalBlock.setRegistryName("gregtech", "optical_pipe_normal");
        laserBlock = new BlockLaserPipe(LaserPipeType.NORMAL);
        laserBlock.setRegistryName("gregtech", "laser_pipe_normal");
        TileEntity.register("gregtech:optical_pipe", TileEntityOpticalPipe.class);
        TileEntity.register("gregtech:laser_pipe", TileEntityLaserPipe.class);
        fluidBlock = new BlockFluidPipe(FluidPipeType.NORMAL, Materials.Copper.getRegistry());
        fluidBlock.setRegistryName("gregtech", "pipe_family_test_fluid");
        fluidBlock.addPipeMaterial(Materials.Copper, new FluidPipeProperties(1000, 1000, true, true, true, true));
        TileEntity.register("gregtech:pipe_family_test_fluid", PipeTestFluidPipe.class);
        initialized = true;
    }

    static TileEntityCable cable(ConfigurationTestWorld world, BlockPos pos) {
        TileEntityCable cable = new TileEntityCable();
        world.put(pos, cable, cableBlock.getDefaultState());
        cable.setPipeData(cableBlock, Insulation.CABLE_SINGLE, Materials.Copper);
        return cable;
    }

    static TileEntityOpticalPipe optical(ConfigurationTestWorld world, BlockPos pos) {
        TileEntityOpticalPipe pipe = new TileEntityOpticalPipe();
        world.put(pos, pipe, opticalBlock.getDefaultState());
        pipe.setPipeData(opticalBlock, OpticalPipeType.NORMAL);
        return pipe;
    }

    static TileEntityLaserPipe laser(ConfigurationTestWorld world, BlockPos pos) {
        TileEntityLaserPipe pipe = new TileEntityLaserPipe();
        world.put(pos, pipe, laserBlock.getDefaultState());
        pipe.setPipeData(laserBlock, LaserPipeType.NORMAL);
        return pipe;
    }

    static PipeTestFluidPipe fluid(ConfigurationTestWorld world, BlockPos pos) {
        PipeTestFluidPipe pipe = new PipeTestFluidPipe();
        world.put(pos, pipe, fluidBlock.getDefaultState());
        pipe.setPipeData(fluidBlock, FluidPipeType.NORMAL, Materials.Copper);
        return pipe;
    }
}
