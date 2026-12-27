package gregtech.api.metatileentity;

import dev.orthlib.minecraft.updates.ChunkUpdates;
import dev.orthlib.minecraft.updates.ChunkUpdating;
import gregtech.api.block.BlockStateTileEntity;
import gregtech.api.metatileentity.interfaces.ISyncedTileEntity;
import gregtech.api.network.PacketDataList;
import gregtech.api.util.GTLog;
import gregtech.api.util.Mods;
import gregtech.api.util.world.LoadedWorld;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.Arrays;
import java.util.function.Consumer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.PacketBuffer;
import net.minecraft.network.play.server.SPacketUpdateTileEntity;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.Constants;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A tile entity that queues what changed for its clients. On a server OrthLib serves, the position is marked and the
 * queue goes out at the end of a tick in one packet with those of every other tile entity the player has. Anywhere
 * else the tile entity sends a packet of its own.
 */
public abstract class SyncedTileEntityBase extends BlockStateTileEntity implements ISyncedTileEntity, ChunkUpdating {

    public static final int SIZE_THRESHOLD = 10;
    /** The most kept for a tick to come while marking is refused, which is off the server thread. */
    static final int REFUSED_LIMIT = 256;

    /** OrthLib's part in sending, which a test stands in for. */
    interface Feed {

        boolean serves(@Nullable World world);

        boolean mark(@NotNull World world, @NotNull BlockPos pos);
    }

    private static final Feed ORTHLIB = new Feed() {

        private boolean toldUnserved;

        @Override
        public boolean serves(@Nullable World world) {
            if (!(world instanceof WorldServer)) return false;
            if (ChunkUpdates.serves(world)) return true;
            if (!toldUnserved && Mods.CubicChunks.isModLoaded()) {
                toldUnserved = true;
                GTLog.logger.warn("Cubature is installed without OrthLib's adapter for it (orthlib_cubature), "
                        + "so every changed machine and pipe is sent in a packet of its own");
            }
            return false;
        }

        @Override
        public boolean mark(@NotNull World world, @NotNull BlockPos pos) {
            return ChunkUpdates.mark(world, pos);
        }
    };

    private static Feed feed = ORTHLIB;

    static void setFeed(@Nullable Feed feed) {
        SyncedTileEntityBase.feed = feed == null ? ORTHLIB : feed;
    }

    private final PacketDataList updates = new PacketDataList();
    /** How many of the queued updates, the oldest first, are due at the end of this tick. */
    private int sealed;

    public @Nullable TileEntity getNeighbor(EnumFacing facing) {
        if (world == null || pos == null) return null;
        return world.getTileEntity(pos.offset(facing));
    }

    /**
     * {@inheritDoc}
     * <p>
     * Call this on the server thread only: the queue is not safe to write from another thread. Where OrthLib serves the
     * world, a call from another thread is refused its mark and OrthLib logs an error. What it queued waits until this
     * position is marked on the server thread, and while marks are refused only the newest {@value #REFUSED_LIMIT}
     * entries are kept, so one that later entries depend on can be lost.
     */
    @Override
    public final void writeCustomData(int discriminator, @NotNull Consumer<@NotNull PacketBuffer> dataWriter) {
        ByteBuf backedBuffer = Unpooled.buffer();
        dataWriter.accept(new PacketBuffer(backedBuffer));
        byte[] updateData = Arrays.copyOfRange(backedBuffer.array(), 0, backedBuffer.writerIndex());
        this.updates.add(discriminator, updateData);
        notifyWorld();
    }

    /**
     * Adds all data packets from another synced tile entity. Useful when the old tile is replaced with a new one.
     *
     * @param syncedTileEntityBase other synced tile entity
     */
    public void addPacketsFrom(SyncedTileEntityBase syncedTileEntityBase) {
        if (this == syncedTileEntityBase || syncedTileEntityBase.updates.isEmpty()) return;
        // what was due from the old tile stays due, with all that is queued before it here
        if (syncedTileEntityBase.sealed > 0) this.sealed = this.updates.size() + syncedTileEntityBase.sealed;
        this.updates.addAll(syncedTileEntityBase.updates);
        syncedTileEntityBase.updates.clear();
        syncedTileEntityBase.sealed = 0;
        // all that was queued here may be sealed, and then what was added has no mark of its own
        notifyWorld();
    }

    private void notifyWorld() {
        if (feed.serves(getWorld())) {
            // OrthLib empties the queue of the tile entity in the world every tick, watched or not. It grows past
            // a tick only if a mark is refused, or this one is written to while removed or with its chunk unloaded
            if (!feed.mark(getWorld(), getPos()) && updates.size() - sealed > REFUSED_LIMIT) {
                updates.remove(sealed, 1);
            }
            return;
        }
        @SuppressWarnings("deprecation")
        IBlockState blockState = getBlockType().getStateFromMeta(getBlockMetadata());
        if (canNotifyWorld()) {
            world.notifyBlockUpdate(getPos(), blockState, blockState, 0);
        }
    }

    private boolean canNotifyWorld() {
        // short circuit with packet size to avoid too many hash lookups and instanceof casts
        if (updates.size() > SIZE_THRESHOLD && getWorld() != null && !LoadedWorld.isWatched(getWorld(), getPos())) {
            // nobody has this in view to take what is queued, and whoever comes to see it is sent it whole
            updates.clear();
            return false;
        }
        // assume we can send data regardless
        return true;
    }

    @Override
    public final @Nullable SPacketUpdateTileEntity getUpdatePacket() {
        // where OrthLib serves the world the queue leaves only through it
        if (this.updates.isEmpty() || feed.serves(getWorld())) {
            return null;
        }
        // one binary list instead of a compound per update keyed by its discriminator as a decimal string
        NBTTagCompound updateTag = new NBTTagCompound();
        updateTag.setByteArray("d", this.updates.dumpToBytes());
        return new SPacketUpdateTileEntity(getPos(), 0, updateTag);
    }

    @Override
    public final void onDataPacket(@NotNull NetworkManager net, @NotNull SPacketUpdateTileEntity pkt) {
        NBTTagCompound updateTag = pkt.getNbtCompound();
        // another mod may send this tile's update tag, which getUpdateTag marks as a tile's, or a tag without our data
        if (updateTag.hasKey("id", Constants.NBT.TAG_STRING)) {
            handleUpdateTag(updateTag);
            return;
        }
        receiveEncoded(updateTag.getByteArray("d"));
    }

    @Override
    public final void sealUpdates() {
        this.sealed = this.updates.size();
    }

    @Override
    public final void writeSealedUpdates(@NotNull PacketBuffer out) {
        if (this.sealed > 0) this.updates.write(out, this.sealed);
    }

    @Override
    public final void clearSealedUpdates() {
        this.updates.remove(0, this.sealed);
        this.sealed = 0;
    }

    @Override
    public final void readUpdates(@NotNull PacketBuffer in) {
        byte[] encoded = new byte[in.readableBytes()];
        in.readBytes(encoded);
        receiveEncoded(encoded);
    }

    private void receiveEncoded(byte @NotNull [] encoded) {
        if (encoded.length == 0) return;
        try {
            PacketDataList.forEachEncoded(encoded, (dataId, data) -> {
                ISyncedTileEntity.addCode(dataId, this);
                receiveCustomData(dataId, data);
                ISyncedTileEntity.checkData(data);
            });
        } finally {
            // a receiver that threw leaves its code path behind for the next one's log
            ISyncedTileEntity.reset();
        }
    }

    @Override
    public final @NotNull NBTTagCompound getUpdateTag() {
        NBTTagCompound updateTag = super.getUpdateTag();
        ByteBuf backedBuffer = Unpooled.buffer();
        writeInitialSyncData(new PacketBuffer(backedBuffer));
        byte[] updateData = Arrays.copyOfRange(backedBuffer.array(), 0, backedBuffer.writerIndex());
        updateTag.setByteArray("d", updateData);
        return updateTag;
    }

    @Override
    public final void handleUpdateTag(@NotNull NBTTagCompound tag) {
        super.readFromNBT(tag); // deserializes Forge data and capabilities
        byte[] updateData = tag.getByteArray("d");
        ByteBuf backedBuffer = Unpooled.copiedBuffer(updateData);
        ISyncedTileEntity.track(this);
        receiveInitialSyncData(new PacketBuffer(backedBuffer));
        ISyncedTileEntity.checkData(backedBuffer);
    }
}
