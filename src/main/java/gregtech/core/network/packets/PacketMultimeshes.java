package gregtech.core.network.packets;

import gregtech.api.metatileentity.multiblock.StructureRecord;
import gregtech.api.network.IClientExecutor;
import gregtech.api.network.IPacket;
import gregtech.api.util.GTLog;
import gregtech.client.renderer.look.MultimeshRecords;
import gregtech.common.multimesh.MultimeshRecord;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.network.PacketBuffer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The formed machines of one dimension that a client is to draw, or no longer to draw, in the order the changes
 * happened.
 * <p>
 * A packet that cannot be read is dropped from where it fails; a record that can be read and makes no sense is passed
 * over. Either is logged in one line.
 */
public class PacketMultimeshes implements IPacket, IClientExecutor {

    /** The most changes in one packet. */
    public static final int MAX_CHANGES = 65536;

    /**
     * @param id     the number of the machine's record
     * @param record what to draw, or null to draw the machine no longer
     */
    public record Change(long id, @Nullable MultimeshRecord record) {}

    private int dimension;
    private List<Change> changes;

    @SuppressWarnings("unused")
    public PacketMultimeshes() {}

    public PacketMultimeshes(int dimension, @NotNull List<Change> changes) {
        this.dimension = dimension;
        this.changes = changes;
    }

    public int dimension() {
        return dimension;
    }

    public @NotNull List<Change> changes() {
        return changes;
    }

    @Override
    public void encode(PacketBuffer buf) {
        buf.writeVarInt(dimension);
        buf.writeVarInt(changes.size());
        for (Change change : changes) {
            MultimeshRecord record = change.record();
            buf.writeBoolean(record != null);
            buf.writeVarLong(change.id());
            if (record != null) write(buf, record);
        }
    }

    private static void write(PacketBuffer buf, MultimeshRecord record) {
        buf.writeBlockPos(record.controller());
        buf.writeByte(record.front().getIndex());
        buf.writeByte(record.up().getIndex());
        buf.writeBoolean(record.mirrored());
        buf.writeVarInt(record.count());
        buf.writeString(record.model());
        buf.writeVarInt(record.fitted().size());
        record.fitted().forEach((place, component) -> {
            buf.writeString(place);
            buf.writeString(component);
        });
        BlockPos home = StructureRecord.cubeOf(record.controller());
        buf.writeVarInt(record.cubes().size());
        for (BlockPos cube : record.cubes()) {
            buf.writeByte(cube.getX() - home.getX());
            buf.writeByte(cube.getY() - home.getY());
            buf.writeByte(cube.getZ() - home.getZ());
        }
    }

    @Override
    public void decode(PacketBuffer buf) {
        List<Change> read = new ArrayList<>();
        this.changes = read;
        try {
            this.dimension = buf.readVarInt();
            int size = bounded(buf.readVarInt(), MAX_CHANGES, "changes");
            String skipped = null;
            for (int i = 0; i < size; i++) {
                boolean put = buf.readBoolean();
                long id = buf.readVarLong();
                if (!put) {
                    read.add(new Change(id, null));
                    continue;
                }
                Read record = read(buf);
                if (record.record != null) read.add(new Change(id, record.record));
                else skipped = record.fault;
            }
            if (skipped != null) GTLog.logger.error("Passing over a multimesh record with {}", skipped);
        } catch (RuntimeException e) {
            // where one field is wrong, the place of the next is not known: what was read before it stands
            GTLog.logger.error("Dropping the rest of a multimesh packet: {}", e.toString());
        }
        // the channel reports a payload that was not read to its end
        buf.skipBytes(buf.readableBytes());
    }

    private record Read(
            @Nullable MultimeshRecord record, @Nullable String fault) {}

    private static Read read(PacketBuffer buf) {
        BlockPos controller = buf.readBlockPos();
        int front = buf.readByte();
        int up = buf.readByte();
        boolean mirrored = buf.readBoolean();
        int count = buf.readVarInt();
        String model = buf.readString(MultimeshRecord.MAX_MODEL_LENGTH);

        int places = bounded(buf.readVarInt(), MultimeshRecord.MAX_FITTED, "fitted places");
        Map<String, String> fitted = new TreeMap<>();
        for (int i = 0; i < places; i++) {
            String place = buf.readString(MultimeshRecord.MAX_PLACE_LENGTH);
            fitted.put(place, buf.readString(MultimeshRecord.MAX_CLASS_LENGTH));
        }

        BlockPos home = StructureRecord.cubeOf(controller);
        int size = bounded(buf.readVarInt(), MultimeshRecord.MAX_CUBES, "cubes");
        Set<BlockPos> cubes = new HashSet<>();
        for (int i = 0; i < size; i++) {
            cubes.add(home.add(buf.readByte(), buf.readByte(), buf.readByte()));
        }

        if (front < 0 || front >= EnumFacing.VALUES.length || up < 0 || up >= EnumFacing.VALUES.length) {
            return new Read(null, "a facing of " + front + " and " + up);
        }
        MultimeshRecord record = new MultimeshRecord(
                controller, EnumFacing.VALUES[front], EnumFacing.VALUES[up], mirrored, count, model, fitted, cubes);
        String fault = record.fault();
        return fault == null ? new Read(record, null) : new Read(null, fault);
    }

    private static int bounded(int size, int most, String what) {
        if (size < 0 || size > most) throw new IllegalArgumentException(size + " " + what);
        return size;
    }

    @SideOnly(Side.CLIENT)
    @Override
    public void executeClient(NetHandlerPlayClient handler) {
        MultimeshRecords.receive(dimension, changes);
    }
}
