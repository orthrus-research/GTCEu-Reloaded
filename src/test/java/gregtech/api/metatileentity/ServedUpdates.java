package gregtech.api.metatileentity;

import static org.junit.jupiter.api.Assertions.*;

import dev.orthlib.api.ticks.SectionPosition;
import dev.orthlib.api.world.BlockPosition;
import dev.orthlib.internal.updates.UpdateBytes;
import dev.orthlib.internal.updates.UpdateCollector;
import dev.orthlib.minecraft.updates.ChunkUpdating;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.PacketBuffer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A server world served as OrthLib serves one, with its own collector and packet bytes: the tick's two ends are
 * called by the test. It stands for the one server, so close it after the test.
 */
public final class ServedUpdates implements AutoCloseable {

    private static final String PLAYER = "player";

    private final World server;
    private final boolean cubic;
    private final UpdateCollector<String> collector = new UpdateCollector<>();
    private final List<byte[]> sent = new ArrayList<>();

    /** Refuse marks, as OrthLib does off the server thread. */
    public boolean refusing;
    /** Whether a player has the chunks in view. */
    public boolean watched = true;

    private final UpdateCollector.Host<ChunkUpdating, String> host = new UpdateCollector.Host<>() {

        @Override
        public @Nullable ChunkUpdating find(BlockPosition position) {
            TileEntity tile = server.getTileEntity(new BlockPos(position.x(), position.y(), position.z()));
            return tile instanceof ChunkUpdating updating ? updating : null;
        }

        @Override
        public void seal(ChunkUpdating tile) {
            tile.sealUpdates();
        }

        @Override
        public byte[] write(ChunkUpdating tile) {
            PacketBuffer buffer = new PacketBuffer(Unpooled.buffer());
            tile.writeSealedUpdates(buffer);
            byte[] bytes = new byte[buffer.readableBytes()];
            buffer.readBytes(bytes);
            return bytes;
        }

        @Override
        public void clear(ChunkUpdating tile) {
            tile.clearSealedUpdates();
        }

        @Override
        public Iterable<String> watchers(SectionPosition chunk) {
            return watched ? List.of(PLAYER) : List.of();
        }

        @Override
        public void send(String player, byte[] packet) {
            sent.add(packet);
        }

        @Override
        public void failed(ChunkUpdating tile, BlockPosition position, String doing, Throwable error) {
            throw new AssertionError("Failed to " + doing + " at " + position, error);
        }
    };

    public ServedUpdates(@NotNull World server, boolean cubic) {
        this.server = server;
        this.cubic = cubic;
        SyncedTileEntityBase.setFeed(new SyncedTileEntityBase.Feed() {

            @Override
            public boolean serves(@Nullable World world) {
                return world == server;
            }

            @Override
            public boolean mark(@NotNull World world, @NotNull BlockPos pos) {
                if (refusing) return false;
                collector.mark(
                        new SectionPosition(
                                pos.getX() >> 4, ServedUpdates.this.cubic ? pos.getY() >> 4 : 0, pos.getZ() >> 4),
                        new BlockPosition(pos.getX(), pos.getY(), pos.getZ()));
                return true;
            }
        });
    }

    public void startTick() {
        collector.seal(host);
    }

    /** The packets the player is sent at the end of the tick. */
    public @NotNull List<byte[]> endTick() {
        sent.clear();
        collector.send(server.provider.getDimension(), host);
        return List.copyOf(sent);
    }

    public @NotNull List<byte[]> tick() {
        startTick();
        return endTick();
    }

    /** Reads a packet into a client's world, and returns the positions whose tile entity failed. */
    public static @NotNull List<BlockPos> deliver(byte @NotNull [] packet, @NotNull World client) {
        List<BlockPos> failed = new ArrayList<>();
        UpdateBytes.read(packet, client.provider.getDimension(), new UpdateBytes.Target<ChunkUpdating>() {

            @Override
            public @Nullable ChunkUpdating find(BlockPosition position) {
                TileEntity tile = client.getTileEntity(new BlockPos(position.x(), position.y(), position.z()));
                return tile instanceof ChunkUpdating updating ? updating : null;
            }

            @Override
            public int read(ChunkUpdating tile, byte[] bytes, int from, int length) throws Exception {
                PacketBuffer in = new PacketBuffer(Unpooled.wrappedBuffer(bytes, from, length));
                tile.readUpdates(in);
                return in.readableBytes();
            }

            @Override
            public void failed(ChunkUpdating tile, BlockPosition position, String problem, Throwable error) {
                failed.add(new BlockPos(position.x(), position.y(), position.z()));
            }

            @Override
            public void malformed(String problem) {
                fail(problem);
            }
        });
        return failed;
    }

    @Override
    public void close() {
        SyncedTileEntityBase.setFeed(null);
    }
}
