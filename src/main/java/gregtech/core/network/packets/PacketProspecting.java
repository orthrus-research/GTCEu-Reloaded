package gregtech.core.network.packets;

import gregtech.common.mui.widget.prospector.ProspectorMode;
import io.netty.buffer.Unpooled;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2IntLinkedOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;

public class PacketProspecting {

    public int chunkX;
    public int chunkZ;
    public int playerChunkX;
    public int playerChunkZ;
    public int posX;
    public int posZ;
    public ProspectorMode mode;
    /**
     * What was found, by place in the chunk and then by height. In fluid mode there is one place, and the heights 1,
     * 2 and 3 hold the fluid's name, its yield and how much of the vein is left.
     */
    public Int2ObjectMap<String>[][] map;

    public Set<String> ores;

    @SuppressWarnings("unused")
    public PacketProspecting() {}

    public PacketProspecting(
            int chunkX, int chunkZ, int playerChunkX, int playerChunkZ, int posX, int posZ, ProspectorMode mode) {
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
        this.playerChunkX = playerChunkX;
        this.playerChunkZ = playerChunkZ;
        this.posX = posX;
        this.posZ = posZ;
        this.mode = mode;
        if (mode == ProspectorMode.FLUID) {
            // noinspection unchecked
            map = new Int2ObjectMap[1][1];
        } else {
            // noinspection unchecked
            map = new Int2ObjectMap[16][16];
        }

        ores = new HashSet<>();
    }

    /**
     * Reads what {@link #writePacketData(PacketBuffer)} wrote.
     *
     * @return the packet, or null where the count at its end does not match what was read
     */
    public static PacketProspecting readPacketData(PacketBuffer buffer) {
        PacketProspecting packet = new PacketProspecting(
                buffer.readInt(),
                buffer.readInt(),
                buffer.readInt(),
                buffer.readInt(),
                buffer.readInt(),
                buffer.readInt(),
                ProspectorMode.VALUES[buffer.readInt()]);
        String[] names = new String[buffer.readVarInt()];
        for (int i = 0; i < names.length; i++) names[i] = buffer.readString(1000);
        int aSize = packet.map.length;
        int checkOut = 0;
        for (int i = 0; i < aSize; i++)
            for (int j = 0; j < aSize; j++) {
                int kSize = buffer.readVarInt();
                if (kSize == 0) continue;
                packet.map[i][j] = new Int2ObjectOpenHashMap<>(kSize);
                for (int k = 0; k < kSize; k++) {
                    int y = unfold(buffer.readVarInt());
                    int index = buffer.readVarInt();
                    if (index < 0 || index >= names.length) return null;
                    String name = names[index];
                    packet.map[i][j].put(y, name);
                    if (packet.mode == ProspectorMode.ORE || y == 1) packet.ores.add(name);
                    checkOut++;
                }
            }
        int checkOut2 = buffer.readInt();
        if (checkOut != checkOut2) {
            return null;
        }
        return packet;
    }

    /** Folds a height so that one near zero, above it or below it, takes few bytes as a variable-length number. */
    private static int fold(int y) {
        return (y << 1) ^ (y >> 31);
    }

    private static int unfold(int folded) {
        return (folded >>> 1) ^ -(folded & 1);
    }

    public static PacketProspecting readPacketData(NBTTagCompound nbt) {
        if (nbt.hasKey("buffer")) {
            return PacketProspecting.readPacketData(
                    new PacketBuffer(Unpooled.wrappedBuffer(nbt.getByteArray("buffer"))));
        }
        return null;
    }

    public NBTTagCompound writePacketData() {
        NBTTagCompound nbt = new NBTTagCompound();
        PacketBuffer buffer = new PacketBuffer(Unpooled.buffer());
        writePacketData(buffer);
        byte[] bytes = buffer.array();
        nbt.setByteArray("buffer", bytes);
        return nbt;
    }

    /**
     * Writes the packet. A name is written once, and each block names it by its place in that list: a column holds
     * the same few ores many times over. A height is written whole, so a block may lie at any height a world holds
     * and a column may hold any number of them.
     */
    public void writePacketData(PacketBuffer buffer) {
        buffer.writeInt(chunkX);
        buffer.writeInt(chunkZ);
        buffer.writeInt(playerChunkX);
        buffer.writeInt(playerChunkZ);
        buffer.writeInt(posX);
        buffer.writeInt(posZ);
        buffer.writeInt(mode.ordinal());
        Object2IntMap<String> places = new Object2IntLinkedOpenHashMap<>();
        for (Int2ObjectMap<String>[] row : map) {
            for (Int2ObjectMap<String> cell : row) {
                if (cell == null) continue;
                for (String name : cell.values()) {
                    if (!places.containsKey(name)) places.put(name, places.size());
                }
            }
        }
        buffer.writeVarInt(places.size());
        for (String name : places.keySet()) buffer.writeString(name);
        int checkOut = 0;
        for (Int2ObjectMap<String>[] row : map)
            for (Int2ObjectMap<String> cell : row) {
                if (cell == null) buffer.writeVarInt(0);
                else {
                    buffer.writeVarInt(cell.size());
                    for (Int2ObjectMap.Entry<String> entry : cell.int2ObjectEntrySet()) {
                        buffer.writeVarInt(fold(entry.getIntKey()));
                        buffer.writeVarInt(places.getInt(entry.getValue()));
                        checkOut++;
                    }
                }
            }
        buffer.writeInt(checkOut);
    }

    public void addBlock(int x, int y, int z, String orePrefix) {
        if (map[x][z] == null) map[x][z] = new Int2ObjectOpenHashMap<>();
        map[x][z].put(y, orePrefix);
        if (this.mode == ProspectorMode.ORE || y == 1) ores.add(orePrefix);
    }
}
