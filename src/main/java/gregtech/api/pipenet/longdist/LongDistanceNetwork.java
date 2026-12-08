package gregtech.api.pipenet.longdist;

import gregtech.api.util.world.LoadedWorld;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectMaps;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagLong;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.storage.WorldSavedData;
import net.minecraftforge.common.util.Constants;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A long distance pipeline: the positions of its pipes and of its endpoints, kept with the world.
 * <p>
 * The record is what the network knows. A part of the world that is not loaded is neither read nor loaded to
 * check it: a pipe there stays in the network, and an endpoint there stays an endpoint of it and is out of reach
 * until its part of the world loads. Only where the world is loaded is the record checked against the blocks.
 */
public class LongDistanceNetwork {

    // all pipes and endpoints in this net
    private final ObjectOpenHashSet<BlockPos> longDistancePipeBlocks = new ObjectOpenHashSet<>();
    private final LongDistancePipeType pipeType;
    private final WorldData world;
    // where the endpoints stand, in the order they joined; only the first two that fit each other are used
    private final List<BlockPos> endpointPositions = new ArrayList<>();
    private int activeInputIndex = -1, activeOutputIndex = -1;

    protected LongDistanceNetwork(LongDistancePipeType pipeType, WorldData world) {
        this.pipeType = pipeType;
        this.world = world;
    }

    @Nullable
    public static LongDistanceNetwork get(World world, BlockPos pos) {
        return WorldData.get(world).getNetwork(pos);
    }

    /**
     * Makes one or more networks anew out of this one, beginning at the given positions. The walk follows this
     * network's record and reads the world only where it is loaded, so it loads nothing; every position of the
     * record that still may hold a part ends up in a network.
     */
    protected void recalculateNetwork(Collection<BlockPos> starts) {
        ObjectOpenHashSet<BlockPos> record = new ObjectOpenHashSet<>(this.longDistancePipeBlocks);
        ObjectOpenHashSet<BlockPos> recordedEndpoints = new ObjectOpenHashSet<>(this.endpointPositions);
        invalidateNetwork(true);
        new NetworkBuilder(this.world, this, starts, record, recordedEndpoints).build();
    }

    /**
     * Called from the {@link NetworkBuilder} to set the gathered data
     */
    protected void setData(Collection<BlockPos> pipes, Collection<BlockPos> endpoints) {
        invalidateEndpoints();
        this.longDistancePipeBlocks.clear();
        this.longDistancePipeBlocks.addAll(pipes);
        this.endpointPositions.clear();
        for (BlockPos endpoint : endpoints) addEndpoint(endpoint);
        if (this.longDistancePipeBlocks.isEmpty()) {
            invalidateNetwork(false);
            return;
        }
        for (BlockPos pos : this.longDistancePipeBlocks) {
            this.world.putNetwork(pos, this);
        }
    }

    /**
     * Removes the pipe at the given position and recalculates all neighbour positions if necessary
     */
    public void onRemovePipe(BlockPos pos) {
        // remove the network from that pos
        this.longDistancePipeBlocks.remove(pos);
        this.world.removeNetwork(pos);
        if (this.longDistancePipeBlocks.isEmpty()) {
            invalidateNetwork(false);
            return;
        }
        // find amount of neighbour networks
        List<BlockPos> neighbours = new ArrayList<>();
        BlockPos.MutableBlockPos offsetPos = new BlockPos.MutableBlockPos();
        for (EnumFacing facing : EnumFacing.VALUES) {
            offsetPos.setPos(pos).move(facing);
            LongDistanceNetwork network = world.getNetwork(offsetPos);
            if (network == this) {
                neighbours.add(offsetPos.toImmutable());
            }
        }
        if (neighbours.size() > 1) {
            // the pipe had more than 1 neighbour
            // the network might need to be recalculated for each neighbour
            recalculateNetwork(neighbours);
        }
    }

    private void addEndpoint(BlockPos pos) {
        if (!this.endpointPositions.contains(pos)) {
            this.endpointPositions.add(pos.toImmutable());
        }
    }

    public void onRemoveEndpoint(ILDEndpoint endpoint) {
        // invalidate all linked endpoints
        endpoint.invalidateLink();
        // the links are dropped while the endpoint is still listed, so that the indexes they are found by hold
        invalidateEndpoints();
        this.endpointPositions.remove(endpoint.pos());
        onRemovePipe(endpoint.pos());
    }

    /**
     * Adds a new pipe to the network
     */
    public void onPlacePipe(BlockPos pos) {
        this.longDistancePipeBlocks.add(pos);
        this.world.putNetwork(pos, this);
    }

    /**
     * Adds a new endpoint to the network
     */
    public void onPlaceEndpoint(ILDEndpoint endpoint) {
        addEndpoint(endpoint.pos());
        this.longDistancePipeBlocks.add(endpoint.pos());
        this.world.putNetwork(endpoint.pos(), this);
    }

    /**
     * Merge a network into this network
     */
    protected void mergePipeNet(LongDistanceNetwork network) {
        if (network == this) return;
        if (getPipeType() != network.getPipeType()) {
            throw new IllegalStateException("Can't merge unequal pipe types, "
                    + getPipeType().getName() + " and " + network.getPipeType().getName() + " !");
        }
        // the other network's links are dropped by its own indexes, before its endpoints become this network's
        network.invalidateEndpoints();
        for (BlockPos pos : network.longDistancePipeBlocks) {
            this.world.putNetwork(pos, this);
            this.longDistancePipeBlocks.add(pos);
        }
        for (BlockPos endpoint : network.endpointPositions) addEndpoint(endpoint);
        invalidateEndpoints();
        network.longDistancePipeBlocks.clear();
        network.endpointPositions.clear();
        network.invalidateNetwork(false);
    }

    /**
     * invalidate this network
     */
    protected void invalidateNetwork(boolean removeFromWorld) {
        if (removeFromWorld) {
            for (BlockPos pos : this.longDistancePipeBlocks) {
                this.world.removeNetwork(pos);
            }
        }
        invalidateEndpoints();
        this.longDistancePipeBlocks.clear();
        this.world.networkList.remove(this);
        this.endpointPositions.clear();
    }

    /**
     * Forgets which two endpoints are linked and tells the endpoints that are loaded to look for their link again.
     */
    public void invalidateEndpoints() {
        this.activeInputIndex = -1;
        this.activeOutputIndex = -1;
        World loadedWorld = this.world.getWorld();
        if (loadedWorld == null) return;
        for (BlockPos pos : this.endpointPositions) {
            ILDEndpoint endpoint = loadedEndpoint(loadedWorld, pos);
            if (endpoint != null) endpoint.invalidateLink();
        }
    }

    /**
     * @return the endpoint that stands at the position, or null if that part of the world is not loaded or holds no
     *     endpoint of this network's kind. Nothing is loaded to look.
     */
    @Nullable
    private ILDEndpoint loadedEndpoint(World loadedWorld, BlockPos pos) {
        if (!LoadedWorld.isLoaded(loadedWorld, pos)) return null;
        ILDEndpoint endpoint = ILDEndpoint.tryGet(loadedWorld, pos);
        return endpoint != null && endpoint.isValid() && endpoint.getPipeType() == this.pipeType ? endpoint : null;
    }

    /**
     * Finds the first other endpoint for the given endpoint connected to this network.
     * <p>
     * The two endpoints that are linked stay linked while one of them stands in a part of the world that is not
     * loaded: the other then has no endpoint to hand its contents to, and gets it back when that part loads. An
     * endpoint that is not loaded is never passed over for a later one, since which way it faces is not known.
     *
     * @param endpoint endpoint to find another endpoint for
     * @return other endpoint or null if none is found or the other one is not loaded
     */
    @Nullable
    public ILDEndpoint getOtherEndpoint(ILDEndpoint endpoint) {
        // return null for invalid network configurations
        if (!isValid() || (!endpoint.isInput() && !endpoint.isOutput())) return null;
        World loadedWorld = this.world.getWorld();
        if (loadedWorld == null) return null;

        // two rounds: the second after a link that no longer holds was dropped
        for (int round = 0; round < 2; round++) {
            // check if endpoint really exists in this network
            int thisIndex = this.endpointPositions.indexOf(endpoint.pos());
            if (thisIndex < 0) {
                // the record does not know this endpoint, so it is wrong: the network is made anew from here
                recalculateNetwork(Collections.singleton(endpoint.pos().toImmutable()));
                return null;
            }

            if (isIOIndexInvalid()) {
                // current endpoint indexes are invalid
                invalidateEndpoints();
            } else if (this.activeInputIndex >= 0) {
                // there is an active input and output endpoint
                BlockPos in = this.endpointPositions.get(this.activeInputIndex);
                BlockPos out = this.endpointPositions.get(this.activeOutputIndex);
                boolean isIn = thisIndex == this.activeInputIndex;
                boolean isOut = thisIndex == this.activeOutputIndex;
                if (!isIn && !isOut) return null;
                if (!this.pipeType.satisfiesMinLength(in, out) || isIn != endpoint.isInput()) {
                    invalidateEndpoints();
                    continue;
                }
                BlockPos otherPos = isIn ? out : in;
                // the other end is in a part of the world that is not loaded: no link for now, and the two stay paired
                if (!LoadedWorld.isLoaded(loadedWorld, otherPos)) return null;
                ILDEndpoint other = loadedEndpoint(loadedWorld, otherPos);
                if (other != null && other.isInput() != endpoint.isInput() && (other.isInput() || other.isOutput())) {
                    return other;
                }
                // the other end is loaded and is no endpoint any more, or was turned around
                invalidateEndpoints();
                if (other == null) this.endpointPositions.remove(otherPos);
                continue;
            }

            // find a valid endpoint in this net
            BlockPos otherPos = find(loadedWorld, endpoint);
            if (otherPos == null) return null;
            ILDEndpoint other = loadedEndpoint(loadedWorld, otherPos);
            if (other == null) return null;
            // set active endpoints
            thisIndex = this.endpointPositions.indexOf(endpoint.pos());
            int otherIndex = this.endpointPositions.indexOf(otherPos);
            this.activeOutputIndex = endpoint.isOutput() ? thisIndex : otherIndex;
            this.activeInputIndex = endpoint.isInput() ? thisIndex : otherIndex;
            return other;
        }
        return null;
    }

    /**
     * @return where the first endpoint stands that fits the given one, or null if there is none or if an endpoint
     *     that might be it stands in a part of the world that is not loaded
     */
    @Nullable
    private BlockPos find(World loadedWorld, ILDEndpoint endpoint) {
        for (int i = 0; i < this.endpointPositions.size(); i++) {
            BlockPos pos = this.endpointPositions.get(i);
            if (pos.equals(endpoint.pos()) || !this.pipeType.satisfiesMinLength(endpoint.pos(), pos)) continue;
            if (!LoadedWorld.isLoaded(loadedWorld, pos)) return null;
            ILDEndpoint other = loadedEndpoint(loadedWorld, pos);
            if (other == null) {
                // loaded, and no endpoint stands there any more
                this.endpointPositions.remove(i--);
                continue;
            }
            if ((other.isOutput() || other.isInput()) && other.isInput() != endpoint.isInput()) {
                // found valid endpoint with minimum distance
                return pos;
            }
        }
        return null;
    }

    public boolean isIOIndexInvalid() {
        return (this.activeInputIndex >= 0 && this.activeInputIndex >= this.endpointPositions.size())
                || (this.activeOutputIndex >= 0 && this.activeOutputIndex >= this.endpointPositions.size())
                || this.activeInputIndex < 0 != this.activeOutputIndex < 0;
    }

    /**
     * @return where the endpoint stands that the pipeline takes its contents from, or null if no two are linked
     */
    @Nullable
    public BlockPos getActiveInput() {
        return isIOIndexInvalid() || this.activeInputIndex < 0
                ? null
                : this.endpointPositions.get(this.activeInputIndex);
    }

    /**
     * @return where the endpoint stands that the pipeline hands its contents to, or null if no two are linked
     */
    @Nullable
    public BlockPos getActiveOutput() {
        return isIOIndexInvalid() || this.activeOutputIndex < 0
                ? null
                : this.endpointPositions.get(this.activeOutputIndex);
    }

    /** Adds what this network recorded of itself to the given record of positions and of endpoints among them. */
    void copyRecordInto(Collection<BlockPos> positions, Collection<BlockPos> endpoints) {
        positions.addAll(this.longDistancePipeBlocks);
        endpoints.addAll(this.endpointPositions);
    }

    /**
     * @return whether an endpoint of this network stands at the position, by the network's record
     */
    public boolean isEndpoint(BlockPos pos) {
        return this.endpointPositions.contains(pos);
    }

    /**
     * @return the total amount of connected ld pipe blocks and endpoints
     */
    public int getTotalSize() {
        return this.longDistancePipeBlocks.size();
    }

    /**
     * @return the total amount of connected endpoints, those in parts of the world that are not loaded among them
     */
    public int getEndpointAmount() {
        return this.endpointPositions.size();
    }

    /**
     * @return the total amount of connected ld pipe blocks
     */
    public int getPipeAmount() {
        return getTotalSize() - getEndpointAmount();
    }

    /**
     * @return if this network has more than one endpoint
     */
    public boolean isValid() {
        return getEndpointAmount() > 1;
    }

    public LongDistancePipeType getPipeType() {
        return pipeType;
    }

    /**
     * Stores all pipe data for a world/dimension
     */
    public static class WorldData extends WorldSavedData {

        private static final Object2ObjectOpenHashMap<World, WorldData> WORLD_DATA_MAP =
                new Object2ObjectOpenHashMap<>();

        // A chunk pos to block pos to network map map
        private final Long2ObjectMap<Object2ObjectMap<BlockPos, LongDistanceNetwork>> networks =
                new Long2ObjectOpenHashMap<>();
        // All existing networks in this world
        private final ObjectOpenHashSet<LongDistanceNetwork> networkList = new ObjectOpenHashSet<>();
        private WeakReference<World> worldRef = new WeakReference<>(null);

        public WorldData(String name) {
            super(name);
        }

        public static WorldData get(World world) {
            WorldData worldData = WORLD_DATA_MAP.get(world);
            if (worldData != null) {
                return worldData;
            }
            // one record for each dimension, the overworld's under the bare name
            int dimension = world.provider.getDimension();
            String DATA_ID = dimension == 0 ? "long_dist_pipe" : "long_dist_pipe." + dimension;
            WorldData netWorldData = (WorldData) world.loadData(WorldData.class, DATA_ID);
            if (netWorldData == null) {
                netWorldData = new WorldData(DATA_ID);
                world.setData(DATA_ID, netWorldData);
            }
            // cache loaded data too, not only new data; unload removes it again
            WORLD_DATA_MAP.put(world, netWorldData);
            netWorldData.setWorldAndInit(world);
            return netWorldData;
        }

        /**
         * Mark the world's data for saving and stop caching it, so the unloaded world can be collected.
         */
        public static void unload(World world) {
            WorldData worldData = WORLD_DATA_MAP.remove(world);
            if (worldData != null) worldData.markDirty();
        }

        private static long getChunkPos(BlockPos pos) {
            return ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4);
        }

        /**
         * Sets the world. The endpoints are known by where they stand, so none is loaded to look for it.
         */
        protected void setWorldAndInit(World world) {
            this.worldRef = new WeakReference<>(world);
        }

        public LongDistanceNetwork getNetwork(BlockPos pos) {
            return this.networks
                    .getOrDefault(getChunkPos(pos), Object2ObjectMaps.emptyMap())
                    .get(pos);
        }

        private void putNetwork(BlockPos pos, LongDistanceNetwork network) {
            long chunkPos = getChunkPos(pos);
            Object2ObjectMap<BlockPos, LongDistanceNetwork> chunkNetworks = this.networks.get(chunkPos);
            if (chunkNetworks == null) {
                chunkNetworks = new Object2ObjectOpenHashMap<>();
                this.networks.put(chunkPos, chunkNetworks);
            }
            chunkNetworks.put(pos, network);
            this.networkList.add(network);
        }

        private void removeNetwork(BlockPos pos) {
            long chunkPos = getChunkPos(pos);
            Object2ObjectMap<BlockPos, LongDistanceNetwork> chunkNetworks = this.networks.get(chunkPos);
            if (chunkNetworks != null) {
                chunkNetworks.remove(pos);
                if (chunkNetworks.isEmpty()) {
                    this.networks.remove(chunkPos);
                }
            }
        }

        @Override
        public void readFromNBT(@NotNull NBTTagCompound nbtTagCompound) {
            this.networks.clear();
            this.networkList.clear();
            NBTTagList list = nbtTagCompound.getTagList("nets", Constants.NBT.TAG_COMPOUND);
            for (NBTBase nbt : list) {
                NBTTagCompound tag = (NBTTagCompound) nbt;
                LongDistancePipeType pipeType = LongDistancePipeType.getPipeType(tag.getString("class"));
                LongDistanceNetwork ld = pipeType.createNetwork(this);
                ld.activeInputIndex = tag.getInteger("in");
                ld.activeOutputIndex = tag.getInteger("out");
                this.networkList.add(ld);
                for (BlockPos pos : readPositions(tag, "pipes")) {
                    putNetwork(pos, ld);
                    ld.longDistancePipeBlocks.add(pos);
                }
                for (BlockPos pos : readPositions(tag, "endpoints")) {
                    // an endpoint is a part of its network; a record that lists one elsewhere is not followed
                    if (ld.longDistancePipeBlocks.contains(pos)) ld.addEndpoint(pos);
                }
            }
        }

        @NotNull
        @Override
        public NBTTagCompound writeToNBT(@NotNull NBTTagCompound nbtTagCompound) {
            NBTTagList list = new NBTTagList();
            for (LongDistanceNetwork network : this.networkList) {
                NBTTagCompound tag = new NBTTagCompound();
                list.appendTag(tag);

                String name = network.getPipeType().getName();
                tag.setString("class", name);
                tag.setInteger("in", network.activeInputIndex);
                tag.setInteger("out", network.activeOutputIndex);

                writePositions(tag, "pipes", network.longDistancePipeBlocks);
                writePositions(tag, "endpoints", network.endpointPositions);
            }
            nbtTagCompound.setTag("nets", list);
            return nbtTagCompound;
        }

        public World getWorld() {
            return this.worldRef.get();
        }

        /**
         * Positions are saved as three numbers each. A position packed into one number keeps twelve bits of its
         * height, which a world taller than that does not fit into.
         */
        private static void writePositions(NBTTagCompound tag, String name, Collection<BlockPos> positions) {
            int[] xyz = new int[positions.size() * 3];
            int i = 0;
            for (BlockPos pos : positions) {
                xyz[i++] = pos.getX();
                xyz[i++] = pos.getY();
                xyz[i++] = pos.getZ();
            }
            tag.setIntArray(name + "_xyz", xyz);
        }

        /**
         * Reads positions as {@link #writePositions} saves them, or as they were saved before, packed into one
         * number each.
         */
        private static List<BlockPos> readPositions(NBTTagCompound tag, String name) {
            List<BlockPos> positions = new ArrayList<>();
            if (tag.hasKey(name + "_xyz", Constants.NBT.TAG_INT_ARRAY)) {
                int[] xyz = tag.getIntArray(name + "_xyz");
                for (int i = 0; i + 2 < xyz.length; i += 3) {
                    positions.add(new BlockPos(xyz[i], xyz[i + 1], xyz[i + 2]));
                }
                return positions;
            }
            for (NBTBase packed : tag.getTagList(name, Constants.NBT.TAG_LONG)) {
                positions.add(BlockPos.fromLong(((NBTTagLong) packed).getLong()));
            }
            return positions;
        }
    }
}
