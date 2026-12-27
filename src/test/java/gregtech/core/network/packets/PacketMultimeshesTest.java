package gregtech.core.network.packets;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.common.multimesh.MultimeshRecord;
import gregtech.core.network.packets.PacketMultimeshes.Change;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.network.PacketBuffer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

/** What the packet of formed machines carries, and what a client takes of a bad one. */
class PacketMultimeshesTest {

    private static final BlockPos AT = new BlockPos(-20, 300, 5);
    private static final MultimeshRecord RECORD = new MultimeshRecord(
            AT,
            EnumFacing.EAST,
            EnumFacing.WEST,
            true,
            6,
            "gregtech:multimesh/test",
            Map.of("left", "coil", "right", "coil"),
            Set.of(new BlockPos(-2, 18, 0), new BlockPos(-1, 19, -1)));

    @Test
    void whatIsWrittenIsRead() {
        List<Change> changes = List.of(new Change(7, null), new Change(Long.MAX_VALUE, RECORD), new Change(1, null));
        PacketMultimeshes read = read(buf -> new PacketMultimeshes(-1, changes).encode(buf));
        assertEquals(-1, read.dimension());
        assertEquals(changes, read.changes());
    }

    @Test
    void aRecordThatMakesNoSenseIsPassedOverAndTheRestStands() {
        for (MultimeshRecord bad : List.of(
                with(EnumFacing.UP, 1, "gregtech:a", Set.of(BlockPos.ORIGIN)),
                with(EnumFacing.NORTH, -1, "gregtech:a", Set.of(BlockPos.ORIGIN)),
                with(EnumFacing.NORTH, MultimeshRecord.MAX_COUNT + 1, "gregtech:a", Set.of(BlockPos.ORIGIN)),
                with(EnumFacing.NORTH, 1, "", Set.of(BlockPos.ORIGIN)),
                with(EnumFacing.NORTH, 1, "gregtech:a", Set.of()))) {
            assertNotNull(bad.fault());
            PacketMultimeshes read = read(buf ->
                    new PacketMultimeshes(0, List.of(new Change(1, bad), new Change(2, RECORD))).encode(buf));
            assertEquals(List.of(new Change(2, RECORD)), read.changes(), bad.toString());
        }
    }

    @Test
    void aFacingThatIsNoneIsPassedOver() {
        PacketMultimeshes read = read(buf -> {
            head(buf, 2);
            buf.writeBoolean(true);
            buf.writeVarLong(1);
            buf.writeBlockPos(AT);
            buf.writeByte(9);
            buf.writeByte(-1);
            buf.writeBoolean(false);
            buf.writeVarInt(0);
            buf.writeString("gregtech:a");
            buf.writeVarInt(0);
            buf.writeVarInt(0);
            buf.writeBoolean(false);
            buf.writeVarLong(2);
        });
        assertEquals(List.of(new Change(2, null)), read.changes());
    }

    @Test
    void whatCannotBeReadEndsThePacketThere() {
        List<Consumer<PacketBuffer>> tails = List.of(
                // cut short
                buf -> buf.writeBoolean(true),
                // a name longer than is read
                buf -> {
                    start(buf);
                    buf.writeString("a".repeat(MultimeshRecord.MAX_MODEL_LENGTH + 1));
                },
                // more places than are read
                buf -> {
                    start(buf);
                    buf.writeString("gregtech:a");
                    buf.writeVarInt(Integer.MAX_VALUE);
                },
                // fewer than no cubes
                buf -> {
                    start(buf);
                    buf.writeString("gregtech:a");
                    buf.writeVarInt(0);
                    buf.writeVarInt(-1);
                });
        for (Consumer<PacketBuffer> tail : tails) {
            PacketMultimeshes read = read(buf -> {
                head(buf, 2);
                buf.writeBoolean(false);
                buf.writeVarLong(5);
                tail.accept(buf);
            });
            assertEquals(List.of(new Change(5, null)), read.changes());
        }
        assertEquals(
                List.of(),
                read(buf -> head(buf, PacketMultimeshes.MAX_CHANGES + 1)).changes());
        assertEquals(List.of(), read(buf -> head(buf, -1)).changes());
        assertEquals(List.of(), read(buf -> {}).changes());
    }

    private static MultimeshRecord with(EnumFacing up, int count, String model, Set<BlockPos> cubes) {
        return new MultimeshRecord(BlockPos.ORIGIN, EnumFacing.NORTH, up, false, count, model, Map.of(), cubes);
    }

    private static void head(PacketBuffer buf, int changes) {
        buf.writeVarInt(0);
        buf.writeVarInt(changes);
    }

    /** A record up to its model. */
    private static void start(PacketBuffer buf) {
        buf.writeBoolean(true);
        buf.writeVarLong(1);
        buf.writeBlockPos(AT);
        buf.writeByte(2);
        buf.writeByte(2);
        buf.writeBoolean(false);
        buf.writeVarInt(0);
    }

    private static PacketMultimeshes read(Consumer<PacketBuffer> write) {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        write.accept(buf);
        PacketMultimeshes packet = new PacketMultimeshes();
        packet.decode(buf);
        assertEquals(0, buf.readableBytes(), "the payload is read to its end");
        return packet;
    }
}
