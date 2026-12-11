package gregtech.api.pipenet.longdist;

import gregtech.api.util.world.LoadedWorld;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

/**
 * Makes a long distance network anew, as one network or as the several it has fallen into.
 * <p>
 * The walk follows what the network recorded of itself and reads the world only where it is loaded. There the
 * blocks decide: a recorded position that holds no part any more is left out, and a part the record did not know is
 * taken in. Where the world is not loaded the record stands, so nothing is loaded and nothing is made to look; a
 * pipeline that runs through parts of the world nobody is near keeps its network as it was built.
 * <p>
 * An endpoint joins a pipeline at its front or at its back only, and a pipeline does not run on through an
 * endpoint.
 */
public class NetworkBuilder {

    private final LongDistanceNetwork.WorldData worldData;
    private final LongDistanceNetwork originalNetwork;
    private final LongDistancePipeType pipeType;
    private final World world;
    private final List<BlockPos> starts = new ArrayList<>();
    /** The positions the network held, and those of the networks the walk ran into. */
    private final ObjectOpenHashSet<BlockPos> record;
    /** The positions of the record at which an endpoint stands. */
    private final ObjectOpenHashSet<BlockPos> recordedEndpoints;

    private final ObjectOpenHashSet<BlockPos> walked = new ObjectOpenHashSet<>();
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private boolean originalUsed;

    private enum Part {
        NONE,
        PIPE,
        ENDPOINT
    }

    NetworkBuilder(
            LongDistanceNetwork.WorldData worldData,
            LongDistanceNetwork network,
            Collection<BlockPos> starts,
            ObjectOpenHashSet<BlockPos> record,
            ObjectOpenHashSet<BlockPos> recordedEndpoints) {
        this.worldData = Objects.requireNonNull(worldData);
        this.originalNetwork = Objects.requireNonNull(network);
        this.pipeType = network.getPipeType();
        this.world = worldData.getWorld();
        this.starts.addAll(starts);
        this.record = record;
        this.recordedEndpoints = recordedEndpoints;
    }

    /**
     * Walks from each starting position that an earlier walk did not reach, and then from whatever the record
     * holds that none of them reached, so that every part ends up in a network.
     */
    void build() {
        if (this.world == null) return;
        for (BlockPos start : this.starts) walkFrom(start);
        int known;
        do {
            known = this.record.size();
            for (BlockPos left : new ArrayList<>(this.record)) walkFrom(left);
            // a walk that ran into another network took that network's record in
        } while (this.record.size() != known);
    }

    private void walkFrom(BlockPos start) {
        if (this.walked.contains(start)) return;
        Part first = partAt(start, null);
        if (first == Part.NONE) return;

        List<BlockPos> pipes = new ArrayList<>();
        List<BlockPos> endpoints = new ArrayList<>();
        ArrayDeque<BlockPos> branches = new ArrayDeque<>();
        take(start.toImmutable(), first, pipes, endpoints);
        // a walk that begins at an endpoint follows the pipeline at its front and at its back
        EnumFacing.Axis only = first == Part.ENDPOINT ? axisOfEndpoint(start) : null;
        branches.add(start.toImmutable());
        boolean fromEndpoint = first == Part.ENDPOINT;

        while (!branches.isEmpty()) {
            BlockPos current = branches.poll();
            for (EnumFacing facing : EnumFacing.VALUES) {
                if (fromEndpoint && only != null && facing.getAxis() != only) continue;
                this.pos.setPos(current).move(facing);
                if (this.walked.contains(this.pos)) continue;
                Part part = partAt(this.pos, facing);
                if (part == Part.NONE) continue;
                BlockPos found = this.pos.toImmutable();
                take(found, part, pipes, endpoints);
                if (part == Part.PIPE) branches.add(found);
            }
            fromEndpoint = false;
        }

        LongDistanceNetwork network;
        if (this.originalUsed) {
            network = this.pipeType.createNetwork(this.worldData);
        } else {
            network = this.originalNetwork;
            this.originalUsed = true;
        }
        network.setData(pipes, endpoints);
    }

    private void take(BlockPos found, Part part, List<BlockPos> pipes, List<BlockPos> endpoints) {
        this.walked.add(found);
        LongDistanceNetwork other = this.worldData.getNetwork(found);
        if (other != null && other.getPipeType() == this.pipeType) {
            // the walk ran into another network: what that one recorded is followed as well, and it is dissolved
            other.copyRecordInto(this.record, this.recordedEndpoints);
            other.invalidateNetwork(true);
        }
        pipes.add(found);
        if (part == Part.ENDPOINT) endpoints.add(found);
    }

    /**
     * @param reachedBy the side the walk came from, or null where it begins
     * @return what stands at the position: by the blocks where the world is loaded, by the record where it is not
     */
    private Part partAt(BlockPos at, @Nullable EnumFacing reachedBy) {
        if (this.world.isOutsideBuildHeight(at)) return Part.NONE;
        if (!LoadedWorld.isLoaded(this.world, at)) {
            if (this.recordedEndpoints.contains(at)) return Part.ENDPOINT;
            if (this.record.contains(at)) return Part.PIPE;
            LongDistanceNetwork other = this.worldData.getNetwork(at);
            if (other == null || other.getPipeType() != this.pipeType) return Part.NONE;
            return other.isEndpoint(at) ? Part.ENDPOINT : Part.PIPE;
        }
        IBlockState state = this.world.getBlockState(at);
        if (state.getBlock() instanceof ILDNetworkPart part) {
            return part.getPipeType() == this.pipeType ? Part.PIPE : Part.NONE;
        }
        // an endpoint is a machine, and only a block that has a tile can be one
        if (!state.getBlock().hasTileEntity(state)) return Part.NONE;
        ILDEndpoint endpoint = ILDEndpoint.tryGet(this.world, at);
        if (endpoint == null || endpoint.getPipeType() != this.pipeType) return Part.NONE;
        if (reachedBy != null && endpoint.getFrontFacing().getAxis() != reachedBy.getAxis()) return Part.NONE;
        return Part.ENDPOINT;
    }

    /**
     * @return the axis an endpoint joins a pipeline along, or null where it stands in a part of the world that is
     *     not loaded and its facing is not known
     */
    @Nullable
    private EnumFacing.Axis axisOfEndpoint(BlockPos at) {
        if (!LoadedWorld.isLoaded(this.world, at)) return null;
        ILDEndpoint endpoint = ILDEndpoint.tryGet(this.world, at);
        return endpoint == null ? null : endpoint.getFrontFacing().getAxis();
    }
}
