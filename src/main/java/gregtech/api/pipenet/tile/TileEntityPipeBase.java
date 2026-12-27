package gregtech.api.pipenet.tile;

import static gregtech.api.capability.GregtechDataCodes.*;

import gregtech.api.GregTechAPI;
import gregtech.api.capability.GregtechTileCapabilities;
import gregtech.api.cover.Cover;
import gregtech.api.cover.ShownFaces;
import gregtech.api.metatileentity.NeighborCacheTileEntityBase;
import gregtech.api.metatileentity.SyncedTileEntityBase;
import gregtech.api.pipenet.WorldPipeGraphs;
import gregtech.api.pipenet.block.BlockPipe;
import gregtech.api.pipenet.block.IPipeType;
import gregtech.api.pipenet.engine.PipeGraph;
import gregtech.api.pipenet.engine.PipeNode;
import gregtech.api.unification.material.Material;
import gregtech.api.util.world.LoadedWorld;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import java.util.ArrayDeque;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumParticleTypes;
import net.minecraft.util.ITickable;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.Constants.NBT;
import org.jetbrains.annotations.MustBeInvokedByOverriders;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public abstract class TileEntityPipeBase<PipeType extends Enum<PipeType> & IPipeType<NodeDataType>, NodeDataType>
        extends NeighborCacheTileEntityBase implements IPipeTile<PipeType, NodeDataType> {

    protected final PipeCoverableImplementation coverableImplementation = new PipeCoverableImplementation(this);
    /** What the pipe's facades show, for renderers on any thread; the covers are only the world's thread's. */
    private volatile @NotNull ShownFaces shownFaces = ShownFaces.NONE;

    protected int paintingColor = -1;
    private int connections = 0;
    private int blockedConnections = 0;
    private NodeDataType cachedNodeData;
    private BlockPipe<PipeType, NodeDataType> pipeBlock;
    private PipeType pipeType = getPipeTypeClass().getEnumConstants()[0];

    @Nullable
    private Material frameMaterial;
    // set when this pipe is replaced with a ticking variant to redirect sync packets
    private TileEntityPipeBase<PipeType, NodeDataType> tickingPipe;

    /** The graph pipes of this kind run on in this world, once looked up; null for a kind that keeps out of the graphs. */
    private PipeGraph graph;

    private boolean graphLookedUp;
    /** This pipe in {@link #graph}, while it is the live tile at its position. */
    private PipeNode graphNode;

    public TileEntityPipeBase() {}

    public void setPipeData(BlockPipe<PipeType, NodeDataType> pipeBlock, PipeType pipeType) {
        this.pipeBlock = pipeBlock;
        this.pipeType = pipeType;
        this.cachedNodeData = null;
        if (!getWorld().isRemote) {
            graphNode();
            writeCustomData(UPDATE_PIPE_TYPE, this::writePipeProperties);
        }
    }

    @Override
    public void transferDataFrom(IPipeTile<PipeType, NodeDataType> tileEntity) {
        this.pipeType = tileEntity.getPipeType();
        this.paintingColor = tileEntity.isPainted() ? tileEntity.getPaintingColor() : -1;
        this.connections = tileEntity.getConnections();
        this.blockedConnections = tileEntity.getBlockedConnections();
        this.pipeBlock = tileEntity.getPipeBlock();
        this.cachedNodeData = null;
        if (tileEntity instanceof SyncedTileEntityBase pipeBase) {
            addPacketsFrom(pipeBase);
        }
        tileEntity.getCoverableImplementation().transferDataTo(coverableImplementation);
        setFrameMaterial(tileEntity.getFrameMaterial());
        // a tile that already stands in the world tells its graph of the faces and covers it has now
        graphNode();
    }

    public abstract Class<PipeType> getPipeTypeClass();

    protected final void resetCachedNodeData() {
        this.cachedNodeData = null;
    }

    @Nullable
    @Override
    public Material getFrameMaterial() {
        return frameMaterial;
    }

    public void setFrameMaterial(@Nullable Material frameMaterial) {
        this.frameMaterial = frameMaterial;
        if (world != null && !world.isRemote) {
            writeCustomData(UPDATE_FRAME_MATERIAL, buf -> {
                buf.writeVarInt(
                        frameMaterial == null ? -1 : frameMaterial.getRegistry().getNetworkId());
                buf.writeVarInt(frameMaterial == null ? -1 : frameMaterial.getId());
            });
        }
    }

    @Override
    public boolean supportsTicking() {
        return this instanceof ITickable;
    }

    @Override
    public World getPipeWorld() {
        return getWorld();
    }

    @Override
    public BlockPos getPipePos() {
        return getPos();
    }

    @SuppressWarnings("ConstantConditions") // yes this CAN actually be null
    @Override
    public void markDirty() {
        if (getWorld() != null && getPos() != null) {
            getWorld().markChunkDirty(getPos(), this);
        }
    }

    @Override
    public PipeCoverableImplementation getCoverableImplementation() {
        return coverableImplementation;
    }

    /** What the pipe's facades show, as last published. Any thread. */
    public final @NotNull ShownFaces getShownFaces() {
        return shownFaces;
    }

    final void publishShownFaces(@NotNull ShownFaces shown) {
        this.shownFaces = shown;
    }

    @Override
    public boolean canPlaceCoverOnSide(EnumFacing side) {
        return true;
    }

    @Override
    public IPipeTile<PipeType, NodeDataType> setSupportsTicking() {
        if (supportsTicking()) {
            return this;
        }
        if (this.tickingPipe != null) {
            // pipe was already set to tick before
            // reuse ticking pipe
            return this.tickingPipe;
        }
        // create new tickable tile entity, transfer data, and replace it
        TileEntityPipeBase<PipeType, NodeDataType> newTile = getPipeBlock().createNewTileEntity(true);
        if (!newTile.supportsTicking()) throw new IllegalStateException("Expected pipe to be ticking, but isn't!");
        newTile.setWorld(getWorld());
        newTile.setPos(getPos());
        newTile.transferDataFrom(this);
        this.coverableImplementation.retainForReplacement(newTile.coverableImplementation);
        // the pipe stays where it is in the graph, with the new tile as its own, so no route is found again for this
        newTile.graph = this.graph;
        newTile.graphLookedUp = this.graphLookedUp;
        newTile.graphNode = this.graphNode;
        if (this.graphNode != null) this.graphNode.payload = newTile;
        this.graphNode = null;
        getWorld().setTileEntity(getPos(), newTile);
        this.tickingPipe = newTile;
        return newTile;
    }

    @Override
    public BlockPipe<PipeType, NodeDataType> getPipeBlock() {
        if (pipeBlock == null) {
            Block block = getBlockState().getBlock();
            // noinspection unchecked
            this.pipeBlock = block instanceof BlockPipe blockPipe ? blockPipe : null;
        }
        return pipeBlock;
    }

    @Override
    public int getConnections() {
        return connections;
    }

    @Override
    public int getNumConnections() {
        int count = 0;
        int connections = getConnections();
        while (connections > 0) {
            count++;
            connections = connections & (connections - 1);
        }
        return count;
    }

    @Override
    public int getBlockedConnections() {
        return canHaveBlockedFaces() ? blockedConnections : 0;
    }

    @Override
    public int getPaintingColor() {
        return isPainted() ? paintingColor : getDefaultPaintingColor();
    }

    @Override
    public void setPaintingColor(int paintingColor) {
        this.paintingColor = paintingColor;
        if (!getWorld().isRemote) {
            writeCustomData(UPDATE_INSULATION_COLOR, buffer -> buffer.writeInt(paintingColor));
            markDirty();
        }
    }

    @Override
    public boolean isPainted() {
        return this.paintingColor != -1;
    }

    @Override
    public int getDefaultPaintingColor() {
        return 0xFFFFFF;
    }

    @Override
    public boolean isConnected(EnumFacing side) {
        return isConnected(connections, side);
    }

    public static boolean isConnected(int connections, EnumFacing side) {
        return (connections & 1 << side.getIndex()) > 0;
    }

    @Override
    public void setConnection(EnumFacing side, boolean connected, boolean fromNeighbor) {
        // fix desync between two connections. Can happen if a pipe side is blocked, and a new pipe is placed next to
        // it.
        if (!getWorld().isRemote) {
            if (isConnected(side) == connected) {
                return;
            }
            TileEntity tile = getNeighbor(side);
            // pipes of two families open their faces to each other only if each takes the other
            if (connected
                    && tile instanceof IPipeTile<?, ?> pipeTile
                    && !IPipeTile.sameFamily(this, pipeTile)
                    && !IPipeTile.joinAcrossFamilies(this, side, pipeTile)) {
                return;
            }
            connections = withSideConnection(connections, side, connected);

            graphNode();
            writeCustomData(UPDATE_CONNECTIONS, buffer -> {
                buffer.writeVarInt(connections);
            });
            markDirty();

            if (!fromNeighbor && tile instanceof IPipeTile pipeTile) {
                syncPipeConnections(side, pipeTile);
            }
            if (tile instanceof TileEntityPipeBase<?, ?> beside && !IPipeTile.sameFamily(this, beside)) {
                // each is to the other a place where a route can end, and whether it is one hangs on the face the
                // other has open, which may have been set after this pipe last looked
                checkEndpoints();
                beside.checkEndpoints();
            }
        }
    }

    private void syncPipeConnections(EnumFacing side, IPipeTile<?, ?> pipe) {
        EnumFacing oppositeSide = side.getOpposite();
        boolean neighbourOpen = pipe.isConnected(oppositeSide);
        if (isConnected(side) == neighbourOpen) {
            return;
        }
        if (!neighbourOpen || pipe.getCoverableImplementation().getCoverAtSide(oppositeSide) == null) {
            pipe.setConnection(oppositeSide, !neighbourOpen, true);
        }
    }

    protected int withSideConnection(int blockedConnections, EnumFacing side, boolean connected) {
        int index = 1 << side.getIndex();
        if (connected) {
            return blockedConnections | index;
        } else {
            return blockedConnections & ~index;
        }
    }

    @Override
    public void setFaceBlocked(EnumFacing side, boolean blocked) {
        if (!world.isRemote && canHaveBlockedFaces()) {
            blockedConnections = withSideConnection(blockedConnections, side, blocked);
            writeCustomData(UPDATE_BLOCKED_CONNECTIONS, buf -> {
                buf.writeVarInt(blockedConnections);
            });
            markDirty();
            graphNode();
        }
    }

    @Override
    public boolean isFaceBlocked(EnumFacing side) {
        if (side == null) return true; // says hey, you can't insert from nowhere
        return isFaceBlocked(blockedConnections, side);
    }

    public static boolean isFaceBlocked(int blockedConnections, EnumFacing side) {
        return (blockedConnections & (1 << side.getIndex())) > 0;
    }

    @Override
    public PipeType getPipeType() {
        return pipeType;
    }

    @Override
    public NodeDataType getNodeData() {
        if (cachedNodeData == null) {
            this.cachedNodeData = getPipeBlock().createProperties(this);
        }
        return cachedNodeData;
    }

    private int getCableMark() {
        return paintingColor == -1 ? 0 : paintingColor;
    }

    /**
     * The graph pipes of this kind run on in this world; null on the client, in a world that keeps no data, and for
     * a kind of pipe that {@link #joinsGraph() joins none}.
     */
    public final @Nullable PipeGraph pipeGraph() {
        if (!graphLookedUp) {
            World world = getWorld();
            if (world == null || world.isRemote) return null;
            graph = joinsGraph() ? WorldPipeGraphs.graph(world, getPipeTypeClass()) : null;
            graphLookedUp = true;
        }
        return graph;
    }

    /**
     * Whether pipes of this kind find where to send what they carry by routes through a graph. A kind that hands on
     * from pipe to pipe, as fluid pipes do, needs none and keeps out of one.
     */
    protected boolean joinsGraph() {
        return true;
    }

    /**
     * Calls the action for this pipe and for every pipe joined to it, directly or through others, across joins
     * whose two pipes are painted alike or of which one is unpainted. Paint parts no routes; what is lit or shown
     * for a whole line of pipes stops where the colour changes. Does nothing for a pipe that is in no graph.
     */
    public final void forEachPaintedAlike(Consumer<? super TileEntityPipeBase<?, ?>> action) {
        PipeNode start = enteredGraphNode();
        if (start == null) start = graphNode();
        if (start == null) return;
        Set<PipeNode> reached = new ReferenceOpenHashSet<>();
        ArrayDeque<PipeNode> open = new ArrayDeque<>();
        reached.add(start);
        open.add(start);
        while (!open.isEmpty()) {
            PipeNode node = open.poll();
            if (!(node.payload instanceof TileEntityPipeBase<?, ?> pipe)) continue;
            action.accept(pipe);
            int mark = pipe.getCableMark();
            for (int face = 0; face < PipeGraph.FACES; face++) {
                PipeNode next = node.joined(face);
                if (next == null || !(next.payload instanceof TileEntityPipeBase<?, ?> joined)) continue;
                int nextMark = joined.getCableMark();
                if ((mark == nextMark || mark == 0 || nextMark == 0) && reached.add(next)) open.add(next);
            }
        }
    }

    /**
     * This pipe in its graph, entered if it was not yet there and told of the pipe's faces, weight, kind and covers as
     * they are now; cheap when nothing changed, so it is called wherever any of them may have. Null where pipes of this
     * kind have no graph, and for a tile that is not, or is no longer, the live one at its position.
     */
    public final @Nullable PipeNode graphNode() {
        PipeGraph graph = pipeGraph();
        // a pipe whose part of the world unloads is in no graph, whoever still holds the tile and asks
        if (graph == null || isInvalid() || isOwnPartUnloading()) return null;
        PipeNode node = graphNode;
        // another tile has taken this pipe's place, as its ticking twin does
        if (node != null && node.payload != this) return null;
        boolean look = false;
        if (node == null || node.removed()) {
            BlockPos at = getPos();
            if (getWorld().getTileEntity(at) != this) return null;
            node = graph.at(at.getX(), at.getY(), at.getZ());
            if (node == null) {
                // paint tells pipes apart to the eye and joins or parts none, so every pipe bears the same mark
                node = graph.add(
                        at.getX(),
                        at.getY(),
                        at.getZ(),
                        connections,
                        getBlockedConnections(),
                        PipeGraph.DEFAULT_MARK,
                        0);
            }
            node.payload = this;
            graphNode = node;
            look = true;
        }
        if (node.open() != connections) {
            graph.setOpen(node, connections);
            look = true;
        }
        graph.setBlocked(node, getBlockedConnections());
        graph.setWeight(node, graphWeight());
        graph.setKind(node, graphKind());
        graph.hold(node, coversShapeRoutes() && coverableImplementation.hasAnyCover());
        if (look) checkEndpoints();
        return node;
    }

    /** This pipe in its graph as it was last entered, without telling the graph anything; null if it is not in one. */
    protected final @Nullable PipeNode enteredGraphNode() {
        PipeNode node = graphNode;
        return node == null || node.removed() || node.payload != this ? null : node;
    }

    /** Looks at what stands at each open face that no pipe is joined at, and tells the graph where routes can end. */
    public final void checkEndpoints() {
        PipeNode node = graphNode;
        if (node == null || node.removed() || node.payload != this) return;
        for (EnumFacing face : EnumFacing.VALUES) checkEndpoint(node, face);
    }

    private void checkEndpoint(PipeNode node, EnumFacing face) {
        int index = face.getIndex();
        boolean present = (node.open() & (1 << index)) != 0 && node.joined(index) == null && isGraphEndpoint(face);
        graph.setEndpoint(node, index, present);
    }

    private void leaveGraph() {
        PipeNode node = graphNode;
        graphNode = null;
        if (node != null && node.payload == this && !node.removed()) graph.remove(node);
    }

    /** What crossing this pipe costs a route through its graph. */
    protected long graphWeight() {
        return 0;
    }

    /**
     * What makes this pipe the same as another to whatever is kept for a whole stretch of pipes: pipes whose kinds
     * are not equal are never put in one run of the graph.
     */
    protected @Nullable Object graphKind() {
        return getNodeData();
    }

    /**
     * Whether a cover on this kind of pipe decides what its routes let by. Where it does, a pipe with a cover is kept
     * a junction of its graph, so that whoever reads a route comes by every covered face on it, and the routes of its
     * group are made anew whenever a cover is fitted or taken off.
     */
    protected boolean coversShapeRoutes() {
        return false;
    }

    @Override
    public void onCoversChanged() {
        if (!coversShapeRoutes()) return;
        PipeNode node = graphNode();
        if (node != null) graph.renew(node);
    }

    /** Whether what stands at an open face takes what this kind of pipe carries, so that routes end there. */
    protected boolean isGraphEndpoint(EnumFacing face) {
        return false;
    }

    @Override
    public void onNeighborChanged(@NotNull EnumFacing facing) {
        super.onNeighborChanged(facing);
        PipeNode node = graphNode;
        if (node != null && !node.removed() && node.payload == this) checkEndpoint(node, facing);
    }

    @MustBeInvokedByOverriders
    @Override
    public void onNeighborLoadChanged(@NotNull EnumFacing facing, boolean loaded) {
        super.onNeighborLoadChanged(facing, loaded);
        // the signal of a side that was not loaded was not read
        if (loaded && !getWorld().isRemote) coverableImplementation.updateInputRedstoneSignals();
        PipeNode node = graphNode;
        if (node == null || node.removed() || node.payload != this) return;
        if (loaded) checkEndpoint(node, facing);
        // nothing that unloads is a place for a route to end, and it is not looked at: the world still holds it
        else graph.setEndpoint(node, facing.getIndex(), false);
    }

    @MustBeInvokedByOverriders
    @Override
    public void onOwnPartUnloading() {
        super.onOwnPartUnloading();
        // no route runs through what unloads from now, not only from the game's next update of tiles
        leaveGraph();
    }

    @MustBeInvokedByOverriders
    @Override
    public void invalidate() {
        super.invalidate();
        leaveGraph();
    }

    /**
     * This returns open connections purely for rendering
     *
     * @return open connections
     */
    public int getVisualConnections() {
        int connections = getConnections();
        float selfThickness = getPipeType().getThickness();
        for (EnumFacing facing : EnumFacing.values()) {
            if (isConnected(facing)) {
                if (LoadedWorld.getTile(world, pos.offset(facing)) instanceof IPipeTile<?, ?> pipeTile
                        && pipeTile.isConnected(facing.getOpposite())
                        && pipeTile.getPipeType().getThickness() < selfThickness) {
                    connections |= 1 << (facing.getIndex() + 6);
                }
                if (getCoverableImplementation().getCoverAtSide(facing) != null) {
                    connections |= 1 << (facing.getIndex() + 12);
                }
            }
        }
        return connections;
    }

    public <T> T getCapabilityInternal(Capability<T> capability, @Nullable EnumFacing facing) {
        if (capability == GregtechTileCapabilities.CAPABILITY_COVER_HOLDER) {
            return GregtechTileCapabilities.CAPABILITY_COVER_HOLDER.cast(getCoverableImplementation());
        }
        return super.getCapability(capability, facing);
    }

    @Nullable
    @Override
    public final <T> T getCapability(@NotNull Capability<T> capability, @Nullable EnumFacing facing) {
        T pipeCapability = getPipeBlock() == null ? null : getCapabilityInternal(capability, facing);

        if (capability == GregtechTileCapabilities.CAPABILITY_COVER_HOLDER) {
            return pipeCapability;
        }

        Cover cover = facing == null ? null : coverableImplementation.getCoverAtSide(facing);
        if (cover == null) {
            if (facing == null || isConnected(facing)) {
                return pipeCapability;
            }
            return null;
        }

        T coverCapability = cover.getCapability(capability, pipeCapability);
        if (coverCapability == pipeCapability) {
            if (isConnected(facing)) {
                return pipeCapability;
            }
            return null;
        }
        return coverCapability;
    }

    @Override
    public final boolean hasCapability(@NotNull Capability<?> capability, @Nullable EnumFacing facing) {
        return getCapability(capability, facing) != null;
    }

    @NotNull
    @Override
    public NBTTagCompound writeToNBT(@NotNull NBTTagCompound compound) {
        super.writeToNBT(compound);
        BlockPipe<PipeType, NodeDataType> pipeBlock = getPipeBlock();
        if (pipeBlock != null) {
            // noinspection ConstantConditions
            compound.setString("PipeBlock", pipeBlock.getRegistryName().toString());
        }
        compound.setInteger("PipeType", pipeType.ordinal());
        compound.setInteger("Connections", connections);
        compound.setInteger("BlockedConnections", blockedConnections);
        if (isPainted()) {
            compound.setInteger("InsulationColor", paintingColor);
        }
        compound.setString("FrameMaterial", frameMaterial == null ? "" : frameMaterial.getRegistryName());
        this.coverableImplementation.writeToNBT(compound);
        return compound;
    }

    @Override
    public void readFromNBT(@NotNull NBTTagCompound compound) {
        if (this.tickingPipe != null) {
            this.tickingPipe.readFromNBT(compound);
            return;
        }
        int typeIndex = compound.getInteger("PipeType");
        if (typeIndex < 0 || typeIndex >= getPipeTypeClass().getEnumConstants().length) {
            throw new IllegalArgumentException("Unknown pipe type index: " + typeIndex);
        }
        super.readFromNBT(compound);
        if (compound.hasKey("PipeBlock", NBT.TAG_STRING)) {
            Block block = Block.REGISTRY.getObject(new ResourceLocation(compound.getString("PipeBlock")));
            // noinspection unchecked
            this.pipeBlock = block instanceof BlockPipe blockPipe ? blockPipe : null;
        }
        this.pipeType = getPipeTypeClass().getEnumConstants()[typeIndex];
        resetCachedNodeData();

        if (compound.hasKey("Connections")) {
            connections = compound.getInteger("Connections");
        } else if (compound.hasKey("BlockedConnectionsMap")) {
            connections = 0;
            NBTTagCompound blockedConnectionsTag = compound.getCompoundTag("BlockedConnectionsMap");
            for (String attachmentTypeKey : blockedConnectionsTag.getKeySet()) {
                int blockedConnections = blockedConnectionsTag.getInteger(attachmentTypeKey);
                connections |= blockedConnections;
            }
        }
        blockedConnections = compound.getInteger("BlockedConnections");

        if (compound.hasKey("InsulationColor")) {
            this.paintingColor = compound.getInteger("InsulationColor");
        }
        String frameMaterialName = compound.getString("FrameMaterial");
        if (!frameMaterialName.isEmpty()) {
            this.frameMaterial = GregTechAPI.materialManager.getMaterial(frameMaterialName);
        }

        this.coverableImplementation.readFromNBT(compound);
        if (this.tickingPipe != null && this.coverableImplementation.hasAnyCover()) {
            // one of the covers set the pipe to ticking, and we need to send over the rest of the covers
            this.coverableImplementation.transferDataTo(this.tickingPipe.coverableImplementation);
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        this.coverableImplementation.onLoad();
        // a pipe enters its graph as its tile loads, with the faces it was saved with
        graphNode();
    }

    protected void writePipeProperties(PacketBuffer buf) {
        buf.writeVarInt(pipeType.ordinal());
    }

    protected void readPipeProperties(PacketBuffer buf) {
        this.pipeType = getPipeTypeClass().getEnumConstants()[buf.readVarInt()];
    }

    @Override
    public void writeInitialSyncData(PacketBuffer buf) {
        writePipeProperties(buf);
        buf.writeVarInt(connections);
        buf.writeVarInt(blockedConnections);
        buf.writeInt(paintingColor);
        buf.writeVarInt(frameMaterial == null ? -1 : frameMaterial.getRegistry().getNetworkId());
        buf.writeVarInt(frameMaterial == null ? -1 : frameMaterial.getId());
        this.coverableImplementation.writeInitialSyncData(buf);
    }

    @Override
    public void receiveInitialSyncData(PacketBuffer buf) {
        if (this.tickingPipe != null) {
            this.tickingPipe.receiveInitialSyncData(buf);
            return;
        }
        readPipeProperties(buf);
        this.connections = buf.readVarInt();
        this.blockedConnections = buf.readVarInt();
        this.paintingColor = buf.readInt();
        int registryId = buf.readVarInt();
        int frameMaterialId = buf.readVarInt();
        if (registryId >= 0 && frameMaterialId >= 0) {
            this.frameMaterial =
                    GregTechAPI.materialManager.getRegistry(registryId).getObjectById(frameMaterialId);
        } else {
            this.frameMaterial = null;
        }
        this.coverableImplementation.readInitialSyncData(buf);
        if (this.tickingPipe != null && this.coverableImplementation.hasAnyCover()) {
            // one of the covers set the pipe to ticking, and we need to send over the rest of the covers
            this.coverableImplementation.transferDataTo(this.tickingPipe.coverableImplementation);
        }
    }

    @Override
    public void receiveCustomData(int discriminator, PacketBuffer buf) {
        if (this.tickingPipe != null) {
            this.tickingPipe.receiveCustomData(discriminator, buf);
            return;
        }
        if (discriminator == UPDATE_INSULATION_COLOR) {
            this.paintingColor = buf.readInt();
            scheduleChunkForRenderUpdate();
        } else if (discriminator == UPDATE_CONNECTIONS) {
            this.connections = buf.readVarInt();
            scheduleChunkForRenderUpdate();
        } else if (discriminator == SYNC_COVER_IMPLEMENTATION) {
            this.coverableImplementation.readCustomData(buf.readVarInt(), buf);
        } else if (discriminator == UPDATE_PIPE_TYPE) {
            readPipeProperties(buf);
            // a pipe is told what it is as it is placed, and whatever else it comes to be is sent after this. A
            // pipe taken away and put back within one tick is a new tile on the server only: the tile that stands
            // here still holds the faces, the colour, the frame and the covers of the one taken away
            this.connections = 0;
            this.blockedConnections = 0;
            this.paintingColor = -1;
            this.frameMaterial = null;
            this.coverableImplementation.forgetCovers();
            scheduleChunkForRenderUpdate();
        } else if (discriminator == UPDATE_BLOCKED_CONNECTIONS) {
            this.blockedConnections = buf.readVarInt();
            scheduleChunkForRenderUpdate();
        } else if (discriminator == UPDATE_FRAME_MATERIAL) {
            int registryId = buf.readVarInt();
            int frameMaterialId = buf.readVarInt();
            if (registryId >= 0 && frameMaterialId >= 0) {
                this.frameMaterial =
                        GregTechAPI.materialManager.getRegistry(registryId).getObjectById(frameMaterialId);
            } else {
                this.frameMaterial = null;
            }
            scheduleChunkForRenderUpdate();
        }
    }

    @Override
    public void writeCoverCustomData(int id, Consumer<PacketBuffer> writer) {
        writeCustomData(SYNC_COVER_IMPLEMENTATION, buffer -> {
            buffer.writeVarInt(id);
            writer.accept(buffer);
        });
    }

    @Override
    public void scheduleChunkForRenderUpdate() {
        BlockPos pos = getPos();
        getWorld()
                .markBlockRangeForRenderUpdate(
                        pos.getX() - 1, pos.getY() - 1, pos.getZ() - 1, pos.getX() + 1, pos.getY() + 1, pos.getZ() + 1);
    }

    @Override
    public void notifyBlockUpdate() {
        notifyLoadedNeighbors(true);
    }

    @Override
    public void markAsDirty() {
        markDirty();
    }

    @Override
    public boolean isValidTile() {
        return !isInvalid();
    }

    /**
     * Whether a task scheduled for this pipe may still act: the pipe is neither broken nor replaced, and its chunk is
     * loaded. A chunk unload does not invalidate its tiles, and a task acting on an unloaded pipe would load its chunk
     * again.
     */
    protected boolean isScheduledWorkLive() {
        return !isInvalid() && world != null && world.isBlockLoaded(pos) && world.getTileEntity(pos) == this;
    }

    @Override
    public boolean shouldRefresh(
            @NotNull World world, @NotNull BlockPos pos, IBlockState oldState, IBlockState newSate) {
        return oldState.getBlock() != newSate.getBlock();
    }

    @MustBeInvokedByOverriders
    @Override
    public void onChunkUnload() {
        super.onChunkUnload();
        // the game tells of an unloading at its next update of tiles, and a chunk it kept may by then be back with
        // the tiles it had: a pipe that stands loaded again stays in its graph
        if (!isOwnPartUnloading()
                && getWorld().isBlockLoaded(getPos())
                && getWorld().getTileEntity(getPos()) == this) return;
        leaveGraph();
    }

    public void doExplosion(float explosionPower) {
        getWorld().setBlockToAir(getPos());
        if (!getWorld().isRemote) {
            ((WorldServer) getWorld())
                    .spawnParticle(
                            EnumParticleTypes.SMOKE_LARGE,
                            getPos().getX() + 0.5,
                            getPos().getY() + 0.5,
                            getPos().getZ() + 0.5,
                            10,
                            0.2,
                            0.2,
                            0.2,
                            0.0);
        }
        getWorld()
                .createExplosion(
                        null,
                        getPos().getX() + 0.5,
                        getPos().getY() + 0.5,
                        getPos().getZ() + 0.5,
                        explosionPower,
                        false);
    }
}
