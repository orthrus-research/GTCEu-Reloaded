package gregtech.common.pipelike.beam.tile;

import gregtech.api.pipenet.block.IPipeType;
import gregtech.api.pipenet.engine.PipeNode;
import gregtech.api.pipenet.tile.IPipeTile;
import gregtech.api.pipenet.tile.TileEntityPipeBase;
import gregtech.api.util.TaskScheduler;
import gregtech.api.util.world.LoadedWorld;
import gregtech.common.pipelike.beam.net.BeamNetHandler;
import java.util.EnumMap;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraftforge.common.util.Constants;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A pipe of a beam family, laser or optical. It reaches the endpoint at the other end of its line through a net handler
 * per face, and lights up for a while each time a request passes. The family's pipe exposes its handlers as its
 * capabilities, with placeholders on the client, and decides which connections a line may have.
 */
public abstract class TileEntityBeamPipe<PipeType extends Enum<PipeType> & IPipeType<NodeDataType>, NodeDataType>
        extends TileEntityPipeBase<PipeType, NodeDataType> {

    // the handlers can only be created on the server
    private final EnumMap<EnumFacing, BeamNetHandler<?>> handlers = new EnumMap<>(EnumFacing.class);
    private BeamNetHandler<?> defaultHandler;

    private int ticksActive = 0;
    private int activeDuration = 0;
    private boolean disconnectScheduled;
    private boolean isActive = false;
    // world time this pipe was last lit as part of its line; a mark lasts 100 ticks, so once a second is enough
    private long lastLit;
    private boolean everLit;

    /** Creates the handler for a face, or for unsided queries when {@code facing} is null. */
    protected abstract BeamNetHandler<?> createHandler(@Nullable EnumFacing facing);

    /** The custom data discriminator that tells clients the pipe lit up or went dark. */
    protected abstract int getActiveDataCode();

    /** Whether the pipe, with the connections it has, may also connect on {@code side}: the shape of a line. */
    protected abstract boolean acceptsConnection(IPipeTile<?, ?> pipe, EnumFacing side);

    /** Whether a tile beside the line that is no pipe of the family is an endpoint of it, reached from {@code side}. */
    protected abstract boolean isLineEnd(TileEntity tile, EnumFacing side);

    @Override
    public boolean supportsTicking() {
        return false;
    }

    @Override
    public boolean canHaveBlockedFaces() {
        return false;
    }

    private void initHandlers() {
        for (EnumFacing facing : EnumFacing.VALUES) {
            handlers.put(facing, createHandler(facing));
        }
        defaultHandler = createHandler(null);
    }

    /** The server's handler for a face, or for unsided queries when {@code facing} is null. */
    protected BeamNetHandler<?> getNetHandler(@Nullable EnumFacing facing) {
        if (handlers.isEmpty()) {
            initHandlers();
        }
        return handlers.getOrDefault(facing, defaultHandler);
    }

    @Override
    @SuppressWarnings("unchecked")
    public void transferDataFrom(IPipeTile<PipeType, NodeDataType> tileEntity) {
        super.transferDataFrom(tileEntity);
        var pipe = (TileEntityBeamPipe<PipeType, NodeDataType>) tileEntity;
        if (!pipe.handlers.isEmpty() && pipe.defaultHandler != null) {
            // take handlers from old pipe
            handlers.clear();
            handlers.putAll(pipe.handlers);
            defaultHandler = pipe.defaultHandler;
            defaultHandler.updatePipe(this);
            for (BeamNetHandler<?> handler : handlers.values()) {
                handler.updatePipe(this);
            }
        } else {
            // create new handlers
            initHandlers();
        }
    }

    /** This pipe in the graph its family runs on; null where the world has no graphs, or the tile is gone. */
    @Nullable
    public PipeNode lineNode() {
        PipeNode node = enteredGraphNode();
        return node != null ? node : graphNode();
    }

    /** A line ends where a pipe is open towards something that is no pipe of the family and answers its requests. */
    @Override
    protected boolean isGraphEndpoint(EnumFacing face) {
        TileEntity neighbour = getNeighbor(face);
        // a pipe of the family is never asked: it would answer with a handler of its own
        return neighbour != null && !isOfThisFamily(neighbour) && isLineEnd(neighbour, face.getOpposite());
    }

    private boolean isOfThisFamily(@Nullable Object tile) {
        return tile instanceof TileEntityBeamPipe<?, ?> other && other.getPipeTypeClass() == getPipeTypeClass();
    }

    /**
     * Lights this pipe and the pipes of its line, as far as their paint lets the glow go, after a request
     * through the line reached its endpoint. Every request arrives here; lighting once a second keeps a line lit.
     */
    public void lightLine() {
        long now = getWorld().getTotalWorldTime();
        if (everLit && now >= lastLit && now - lastLit < 20) return;
        forEachPaintedAlike(pipe -> {
            TileEntityBeamPipe<?, ?> line = (TileEntityBeamPipe<?, ?>) pipe;
            line.lastLit = now;
            line.everLit = true;
            line.setActive(true, 100);
        });
    }

    @Override
    public void setConnection(EnumFacing side, boolean connected, boolean fromNeighbor) {
        if (!getWorld().isRemote && connected && !fromNeighbor) {
            if (!acceptsConnection(this, side)) return;

            // check the same for the targeted pipe
            TileEntity tile = LoadedWorld.getTile(getWorld(), getPos().offset(side));
            if (tile instanceof IPipeTile<?, ?> pipeTile
                    && pipeTile.getPipeType().getClass() == this.getPipeType().getClass()
                    && !acceptsConnection(pipeTile, side.getOpposite())) {
                return;
            }
        }
        super.setConnection(side, connected, fromNeighbor);
    }

    public boolean isActive() {
        return this.isActive;
    }

    /**
     * @param active   if the pipe should become active
     * @param duration how long the pipe should be active for
     */
    public void setActive(boolean active, int duration) {
        if (this.isActive != active) {
            this.isActive = active;
            notifyBlockUpdate();
            markDirty();
            writeCustomData(getActiveDataCode(), buf -> buf.writeBoolean(this.isActive));
            if (active) scheduleDisconnect();
        }

        // each mark keeps a lit pipe lit for the full duration again; clients hear only of changes, and a chunk sent
        // to a client carries the lit state
        this.activeDuration = duration;
        if (duration > 0 && active) {
            this.ticksActive = 0;
        }
    }

    /** Schedule the task that turns the pipe off, unless one is already running. */
    private void scheduleDisconnect() {
        if (disconnectScheduled || getWorld() == null || getWorld().isRemote) return;
        disconnectScheduled = true;
        TaskScheduler.scheduleTask(getWorld(), this::queueDisconnect);
    }

    /** Counts a tick of the pipe's lit duration and turns it off when that ends; false ends the task. */
    public boolean queueDisconnect() {
        // an unloaded pipe's next load schedules the task anew from its saved lit state
        if (!isScheduledWorkLive()) {
            disconnectScheduled = false;
            return false;
        }
        if (++this.ticksActive % activeDuration == 0) {
            this.ticksActive = 0;
            disconnectScheduled = false;
            setActive(false, -1);
            return false;
        }
        return true;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        // a pipe saved while active turns off after a while unless something feeds it again
        if (isActive && !getWorld().isRemote) {
            if (activeDuration <= 0) activeDuration = 100;
            scheduleDisconnect();
        }
    }

    @Override
    public void receiveCustomData(int discriminator, PacketBuffer buf) {
        super.receiveCustomData(discriminator, buf);
        if (discriminator == getActiveDataCode()) {
            this.isActive = buf.readBoolean();
            scheduleChunkForRenderUpdate();
        }
    }

    @Override
    public void writeInitialSyncData(PacketBuffer buf) {
        super.writeInitialSyncData(buf);
        buf.writeBoolean(this.isActive);
    }

    @Override
    public void receiveInitialSyncData(PacketBuffer buf) {
        super.receiveInitialSyncData(buf);
        this.isActive = buf.readBoolean();
        scheduleChunkForRenderUpdate();
    }

    @NotNull
    @Override
    public NBTTagCompound writeToNBT(@NotNull NBTTagCompound compound) {
        compound.setBoolean("Active", isActive);
        return super.writeToNBT(compound);
    }

    @Override
    public void readFromNBT(@NotNull NBTTagCompound compound) {
        super.readFromNBT(compound);
        if (compound.hasKey("Active", Constants.NBT.TAG_BYTE)) {
            isActive = compound.getBoolean("Active");
        }
    }

    @Override
    public void onChunkUnload() {
        super.onChunkUnload();
        this.handlers.clear();
    }
}
