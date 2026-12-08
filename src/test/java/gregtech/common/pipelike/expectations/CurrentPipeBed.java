package gregtech.common.pipelike.expectations;

import gregtech.Bootstrap;
import gregtech.api.cover.Cover;
import gregtech.api.cover.CoverDefinition;
import gregtech.api.pipenet.WorldPipeGraphs;
import gregtech.api.pipenet.tile.TileEntityPipeBase;
import gregtech.api.unification.material.Materials;
import gregtech.api.unification.material.properties.FluidPipeProperties;
import gregtech.api.unification.material.properties.ItemPipeProperties;
import gregtech.api.unification.material.properties.WireProperties;
import gregtech.api.util.GTUtility;
import gregtech.api.util.TaskScheduler;
import gregtech.common.covers.CoverConveyor;
import gregtech.common.covers.CoverItemFilter;
import gregtech.common.covers.CoverShutter;
import gregtech.common.covers.DistributionMode;
import gregtech.common.covers.ItemFilterMode;
import gregtech.common.pipelike.beam.tile.TileEntityBeamPipe;
import gregtech.common.pipelike.cable.BlockCable;
import gregtech.common.pipelike.cable.Insulation;
import gregtech.common.pipelike.cable.tile.TileEntityCable;
import gregtech.common.pipelike.fluidpipe.BlockFluidPipe;
import gregtech.common.pipelike.fluidpipe.FluidPipeType;
import gregtech.common.pipelike.fluidpipe.tile.TileEntityFluidPipeTickable;
import gregtech.common.pipelike.itempipe.BlockItemPipe;
import gregtech.common.pipelike.itempipe.ItemPipeType;
import gregtech.common.pipelike.itempipe.tile.TileEntityItemPipe;
import gregtech.common.pipelike.laser.BlockLaserPipe;
import gregtech.common.pipelike.laser.LaserPipeType;
import gregtech.common.pipelike.laser.tile.TileEntityLaserPipe;
import gregtech.common.pipelike.optical.BlockOpticalPipe;
import gregtech.common.pipelike.optical.OpticalPipeType;
import gregtech.common.pipelike.optical.tile.TileEntityOpticalPipe;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.block.state.IBlockState;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ITickable;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.Side;

/**
 * The bed for the pipes as they are today: one tile per pipe, and a pipe graph for every kind but fluid pipes. This is
 * the only class of the
 * expectations that names a pipe class; a new pipe implementation gets a bed of its own beside it.
 *
 * <p>Pipes tick in the order they were placed, which is how a server walks its list of ticking tiles. Tasks the pipes
 * schedule (cable heat) run at the start of each tick, as on a server.
 */
final class CurrentPipeBed implements PipeBed {

    /** Base throughput of the bed's fluid pipe material; a normal pipe of it is rated 60 L a tick. */
    static final int FLUID_BASE_THROUGHPUT = 10;

    private static int blocks;
    private static BlockLaserPipe laserBlock;
    private static BlockOpticalPipe opticalBlock;

    final PipeBedWorld world;

    private final Map<BlockPos, TileEntityPipeBase<?, ?>> pipes = new HashMap<>();
    private final List<TileEntityFluidPipeTickable> fluidPipes = new ArrayList<>();
    private final List<ITickable> ticking = new ArrayList<>();
    private final List<Ticked> ticked = new ArrayList<>();
    private final Map<Integer, BlockFluidPipe> fluidBlocks = new HashMap<>();
    private final Map<List<Number>, BlockItemPipe> itemBlocks = new HashMap<>();
    private final Map<String, BlockCable> cableBlocks = new HashMap<>();
    private long time;
    private int covers;

    /** The pipes as they are today, in a world that keeps data as a server's does. */
    CurrentPipeBed() {
        this(true);
    }

    /**
     * @param keepsData whether the bed's world keeps data; one that keeps none, like the world a preview is drawn
     *     from, has no pipe graphs, and its pipes carry nothing
     */
    CurrentPipeBed(boolean keepsData) {
        Bootstrap.perform();
        this.world = new PipeBedWorld(keepsData);
        world.replaced = pos -> {
            if (this.pipes.containsKey(pos)) breakPipe(pos);
        };
    }

    @Override
    public void fluidPipe(BlockPos pos, int channels) {
        FluidPipeType type = switch (channels) {
            case 1 -> FluidPipeType.NORMAL;
            case 4 -> FluidPipeType.QUADRUPLE;
            case 9 -> FluidPipeType.NONUPLE;
            default -> throw new IllegalArgumentException("no fluid pipe with " + channels + " channels");
        };
        BlockFluidPipe block = fluidBlocks.computeIfAbsent(channels, ignored -> {
            BlockFluidPipe made = new BlockFluidPipe(type, Materials.Copper.getRegistry());
            made.setRegistryName("gregtech", "pipe_bed_fluid_" + blocks++);
            made.addPipeMaterial(
                    Materials.Copper, new FluidPipeProperties(2000, FLUID_BASE_THROUGHPUT, true, true, true, true));
            return made;
        });
        TileEntityFluidPipeTickable pipe = new TileEntityFluidPipeTickable();
        world.put(pos, pipe, block.getDefaultState());
        pipe.setPipeData(block, type, Materials.Copper);
        placed(pos, pipe);
        fluidPipes.add(pipe);
        ticking.add(pipe);
    }

    @Override
    public void itemPipe(BlockPos pos, float stacksPerSecond, int reluctance) {
        BlockItemPipe block = itemBlocks.computeIfAbsent(List.of(stacksPerSecond, reluctance), key -> {
            BlockItemPipe made = new BlockItemPipe(ItemPipeType.NORMAL, Materials.Tin.getRegistry());
            made.setRegistryName("gregtech", "pipe_bed_item_" + blocks++);
            made.addPipeMaterial(Materials.Tin, new ItemPipeProperties(reluctance, stacksPerSecond));
            return made;
        });
        TileEntityItemPipe pipe = (TileEntityItemPipe) block.createNewTileEntity(false);
        world.put(pos, pipe, block.getDefaultState());
        pipe.setPipeData(block, ItemPipeType.NORMAL, Materials.Tin);
        placed(pos, pipe);
    }

    @Override
    public void cable(BlockPos pos, long voltage, int amperage, int lossPerBlock) {
        conductor(pos, Insulation.CABLE_SINGLE, voltage, amperage, lossPerBlock);
    }

    @Override
    public void wire(BlockPos pos, long voltage, int amperage, int lossPerBlock) {
        // a bare wire loses twice what its material is given
        if (lossPerBlock % 2 != 0) throw new IllegalArgumentException("a bare wire's loss is even: " + lossPerBlock);
        conductor(pos, Insulation.WIRE_SINGLE, voltage, amperage, lossPerBlock / 2);
    }

    private void conductor(BlockPos pos, Insulation insulation, long voltage, int amperage, int materialLoss) {
        String key = insulation + "/" + voltage + "/" + amperage + "/" + materialLoss;
        BlockCable block = cableBlocks.computeIfAbsent(key, ignored -> {
            BlockCable made = new BlockCable(insulation, Materials.Copper.getRegistry());
            made.setRegistryName("gregtech", "pipe_bed_cable_" + blocks++);
            made.addPipeMaterial(Materials.Copper, new WireProperties((int) voltage, amperage, materialLoss));
            return made;
        });
        TileEntityCable cable = new TileEntityCable();
        world.put(pos, cable, block.getDefaultState());
        cable.setPipeData(block, insulation, Materials.Copper);
        placed(pos, cable);
    }

    @Override
    public void laserPipe(BlockPos pos) {
        if (laserBlock == null) {
            laserBlock = new BlockLaserPipe(LaserPipeType.NORMAL);
            laserBlock.setRegistryName("gregtech", "pipe_bed_laser");
        }
        TileEntityLaserPipe pipe = new TileEntityLaserPipe();
        world.put(pos, pipe, laserBlock.getDefaultState());
        pipe.setPipeData(laserBlock, LaserPipeType.NORMAL);
        placed(pos, pipe);
    }

    @Override
    public void opticalPipe(BlockPos pos) {
        if (opticalBlock == null) {
            opticalBlock = new BlockOpticalPipe(OpticalPipeType.NORMAL);
            opticalBlock.setRegistryName("gregtech", "pipe_bed_optical");
        }
        TileEntityOpticalPipe pipe = new TileEntityOpticalPipe();
        world.put(pos, pipe, opticalBlock.getDefaultState());
        pipe.setPipeData(opticalBlock, OpticalPipeType.NORMAL);
        placed(pos, pipe);
    }

    @Override
    public boolean lit(BlockPos pos) {
        return ((TileEntityBeamPipe<?, ?>) pipe(pos)).isActive();
    }

    /**
     * Joins a new pipe to the pipes of its family already beside it, as placing a pipe does: one that is open towards
     * the new pipe is joined as it stands, and any other as a pipe placed against it is.
     */
    private void placed(BlockPos pos, TileEntityPipeBase<?, ?> pipe) {
        pipes.put(pos, pipe);
        for (EnumFacing side : EnumFacing.VALUES) {
            TileEntityPipeBase<?, ?> neighbour = pipes.get(pos.offset(side));
            if (neighbour == null || neighbour.getClass() != pipe.getClass()) continue;
            pipe.setConnection(side, true, neighbour.isConnected(side.getOpposite()));
        }
    }

    /**
     * Stands a pipe the bed has no builder for in its world, with every face shut: the bed joins only pipes it
     * built itself, so that whoever stands a pipe of another family here opens its faces the way the game does.
     */
    <P extends TileEntityPipeBase<?, ?>> P stand(BlockPos pos, P pipe, IBlockState state) {
        world.put(pos, pipe, state);
        pipes.put(pos, pipe);
        return pipe;
    }

    /**
     * Unloads the pipes at these positions as the unloading of their chunk does. A chunk unloads whole, so these are
     * to be all the pipes of the bed that stand in the chunks of any of them.
     *
     * @return what loads them again from what they saved, as other tiles of their classes
     */
    Runnable unload(BlockPos... positions) {
        return unload(false, positions);
    }

    /** Tile lookups made through the world since the bed was made. */
    long tileReads() {
        return world.tileReads;
    }

    /**
     * Unloads the pipes at these positions into a chunk the game keeps, as it does where it is set to keep some
     * unloaded chunks for a quicker return.
     *
     * @return what brings the chunk back: the same tiles stand there again, loaded and not validated anew
     */
    Runnable unloadKept(BlockPos... positions) {
        return unload(true, positions);
    }

    private Runnable unload(boolean kept, BlockPos... positions) {
        Set<ChunkPos> chunks = new HashSet<>();
        for (BlockPos pos : positions) chunks.add(new ChunkPos(pos));
        Set<BlockPos> going = new HashSet<>(Arrays.asList(positions));
        for (BlockPos pos : pipes.keySet()) {
            if (chunks.contains(new ChunkPos(pos)) && !going.contains(pos)) {
                throw new IllegalArgumentException("the pipe at " + pos + " stands in a chunk that unloads");
            }
        }
        List<Runnable> loads = new ArrayList<>();
        for (BlockPos pos : positions) {
            TileEntityPipeBase<?, ?> old = pipes.remove(pos);
            if (old == null) throw new IllegalArgumentException("no pipe at " + pos);
            boolean ticks = ticking.remove(old);
            fluidPipes.remove(old);
            NBTTagCompound saved = world.unload(pos);
            loads.add(() -> {
                TileEntityPipeBase<?, ?> loaded;
                if (kept) {
                    loaded = old;
                    world.bringBack(pos, old);
                } else {
                    try {
                        loaded = old.getClass().getDeclaredConstructor().newInstance();
                    } catch (ReflectiveOperationException e) {
                        throw new IllegalStateException(e);
                    }
                    world.load(pos, loaded, saved);
                }
                pipes.put(pos, loaded);
                if (ticks) ticking.add((ITickable) loaded);
                if (loaded instanceof TileEntityFluidPipeTickable fluidPipe) fluidPipes.add(fluidPipe);
            });
        }
        return () -> loads.forEach(Runnable::run);
    }

    /** The pipe at a position as it is now; a pipe is replaced by another tile when it takes to ticking. */
    TileEntityPipeBase<?, ?> pipeAt(BlockPos pos) {
        return pipe(pos);
    }

    @Override
    public void endpoint(BlockPos pos, TileEntity tile) {
        world.put(pos, tile, net.minecraft.init.Blocks.CHEST.getDefaultState());
        if (tile instanceof Ticked needsTicks) ticked.add(needsTicks);
    }

    @Override
    public void open(BlockPos pipe, EnumFacing side) {
        pipe(pipe).setConnection(side, true, false);
    }

    @Override
    public void close(BlockPos pipe, EnumFacing side) {
        pipe(pipe).setConnection(side, false, false);
    }

    @Override
    public void block(BlockPos pipe, EnumFacing side) {
        pipe(pipe).setFaceBlocked(side, true);
    }

    @Override
    public void paint(BlockPos pipe, int colour) {
        pipe(pipe).setPaintingColor(colour);
    }

    @Override
    public <T> T face(BlockPos pipe, EnumFacing side, Capability<T> capability) {
        return pipe(pipe).getCapability(capability, side);
    }

    /** Fits a cover made by {@code factory} to a pipe's face; the pipe may be replaced by its ticking twin for it. */
    private <C extends Cover> C fit(BlockPos pos, EnumFacing side, CoverDefinition.CoverCreator factory) {
        TileEntityPipeBase<?, ?> pipe = pipe(pos);
        CoverDefinition definition =
                new CoverDefinition(GTUtility.gregtechId("pipe_bed_cover_" + covers++), factory, ItemStack.EMPTY);
        @SuppressWarnings("unchecked")
        C cover = (C) definition.createCover(pipe.getCoverableImplementation(), side);
        pipe.getCoverableImplementation().addCover(side, cover);
        TileEntityPipeBase<?, ?> now = (TileEntityPipeBase<?, ?>) world.getTileEntity(pos);
        if (now != pipe) {
            pipes.put(pos, now);
            ticking.add((ITickable) now);
        }
        return cover;
    }

    @Override
    public Gate shutter(BlockPos pos, EnumFacing side) {
        CoverShutter shutter = fit(pos, side, CoverShutter::new);
        // a shutter that is working is shut
        shutter.setWorkingEnabled(false);
        return shutter::setWorkingEnabled;
    }

    @Override
    public void itemFilter(BlockPos pos, EnumFacing side, FilterWay way, Predicate<ItemStack> allows) {
        CoverItemFilter filter = fit(
                pos, side, (definition, holder, face) -> new CoverItemFilter(definition, holder, face, "bed", null) {

                    @Override
                    public boolean testItemStack(ItemStack stack) {
                        return allows.test(stack);
                    }
                });
        filter.setFilterMode(
                switch (way) {
                    case INTO_PIPE -> ItemFilterMode.FILTER_INSERT;
                    case OUT_OF_PIPE -> ItemFilterMode.FILTER_EXTRACT;
                    case BOTH -> ItemFilterMode.FILTER_BOTH;
                });
    }

    @Override
    public void conveyor(BlockPos pos, EnumFacing side, Sharing sharing) {
        CoverConveyor conveyor =
                fit(pos, side, (definition, holder, face) -> new CoverConveyor(definition, holder, face, 1, 6400));
        conveyor.setConveyorMode(CoverConveyor.ConveyorMode.IMPORT);
        conveyor.setDistributionMode(
                switch (sharing) {
                    case FIRST_THAT_TAKES -> DistributionMode.INSERT_FIRST;
                    case EVENLY_EACH_TIME -> DistributionMode.ROUND_ROBIN_PRIO;
                    case EVENLY_OVER_TIME -> DistributionMode.ROUND_ROBIN_GLOBAL;
                });
    }

    @Override
    public void breakPipe(BlockPos pos) {
        TileEntityPipeBase<?, ?> pipe = pipes.remove(pos);
        if (pipe == null) throw new IllegalArgumentException("no pipe at " + pos);
        fluidPipes.remove(pipe);
        ticking.remove(pipe);
        world.take(pos);
    }

    @Override
    public boolean intact(BlockPos pos) {
        return pipes.containsKey(pos);
    }

    @Override
    public int cableHeat(BlockPos pos) {
        TileEntityCable cable = (TileEntityCable) pipe(pos);
        return cable.getTemperature() - cable.getDefaultTemp();
    }

    @Override
    public CableReading cableReading(BlockPos pos) {
        TileEntityCable cable = (TileEntityCable) pipe(pos);
        return new CableReading(cable.getAverageAmperage(), cable.getAverageVoltage(), cable.getCurrentMaxVoltage());
    }

    @Override
    public void tick() {
        world.setTotalWorldTime(++time);
        WorldPipeGraphs.tick(world);
        TaskScheduler.onWorldTick(new TickEvent.WorldTickEvent(Side.SERVER, TickEvent.Phase.START, world));
        for (Ticked endpoint : ticked) endpoint.newTick(time);
        for (int i = 0; i < ticking.size(); i++) ticking.get(i).update();
    }

    @Override
    public long time() {
        return time;
    }

    @Override
    public int fluidRating(BlockPos pipe) {
        return ((TileEntityFluidPipeTickable) pipe(pipe)).getNodeData().getThroughput();
    }

    @Override
    public long fluidHeld() {
        long held = 0;
        for (TileEntityFluidPipeTickable pipe : fluidPipes) {
            for (FluidStack fluid : pipe.getContainedFluids()) if (fluid != null) held += fluid.amount;
        }
        return held;
    }

    @Override
    public int itemRating(BlockPos pipe) {
        return (int) Math.floor(((TileEntityItemPipe) pipe(pipe)).getNodeData().getTransferRate() * 64 + 0.5);
    }

    @Override
    public Map<String, Long> internals() {
        Map<String, Long> counters = new LinkedHashMap<>();
        counters.put("world_tile_reads", world.tileReads);
        counters.put("ticking_pipe_tiles", (long) ticking.size());
        return counters;
    }

    private TileEntityPipeBase<?, ?> pipe(BlockPos pos) {
        TileEntityPipeBase<?, ?> pipe = pipes.get(pos);
        if (pipe == null) throw new IllegalArgumentException("no pipe at " + pos);
        return pipe;
    }
}
