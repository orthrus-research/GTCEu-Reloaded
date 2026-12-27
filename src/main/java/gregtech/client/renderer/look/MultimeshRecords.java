package gregtech.client.renderer.look;

import gregtech.api.util.GTLog;
import gregtech.common.ConfigHolder;
import gregtech.common.multimesh.MultimeshRecord;
import gregtech.core.network.packets.PacketMultimeshes.Change;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.LongConsumer;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.event.world.ChunkEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.NotNull;

/**
 * The formed machines the server has told this client of, each held by {@link MultimeshCells} while the client has one
 * of the machine's cubes. Records may come twice, late and in any order; the last one of an id stands. A record of a
 * model the client does not have is held too: it is drawn once the model is there. Client thread.
 */
@SideOnly(Side.CLIENT)
public final class MultimeshRecords {

    private static final MultimeshRecords CLIENT = new MultimeshRecords(
            MultimeshCells::put,
            MultimeshCells::remove,
            cube -> {
                WorldClient world = Minecraft.getMinecraft().world;
                return world != null
                        && world.isBlockLoaded(
                                new BlockPos(cube.getX() << 4, cube.getY() << 4, cube.getZ() << 4), false);
            },
            // with 3D machines off no model is read, and none is missing
            model -> !ConfigHolder.client.enableThreeDimensionalMachines
                    || Multimeshes.catalogs().containsKey(model));

    private final BiConsumer<Long, MultimeshHold> put;
    private final LongConsumer remove;
    /** Whether the client has a cube. */
    private final Predicate<BlockPos> loaded;

    private final Predicate<ResourceLocation> known;
    private final Map<Long, MultimeshRecord> records = new HashMap<>();
    private final Set<ResourceLocation> unknown = new HashSet<>();

    MultimeshRecords(
            BiConsumer<Long, MultimeshHold> put,
            LongConsumer remove,
            Predicate<BlockPos> loaded,
            Predicate<ResourceLocation> known) {
        this.put = put;
        this.remove = remove;
        this.loaded = loaded;
        this.known = known;
    }

    /** Takes what the server says of the machines of a dimension, unless the client has left it. */
    public static void receive(int dimension, @NotNull List<Change> changes) {
        WorldClient world = Minecraft.getMinecraft().world;
        if (world != null && world.provider.getDimension() == dimension) CLIENT.apply(changes);
    }

    /** Forgets every record, as the client's world unloads. */
    static void clear() {
        CLIENT.forget();
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        CLIENT.dropLeft();
        MultimeshCells.tick();
        MultimeshBuffer.tick();
    }

    @SubscribeEvent
    public static void onChunkUnload(ChunkEvent.Unload event) {
        if (!event.getWorld().isRemote) return;
        int x = event.getChunk().x;
        int z = event.getChunk().z;
        CLIENT.unloading(cube -> cube.getX() == x && cube.getZ() == z);
    }

    /**
     * A cube of the client's world unloads. It may be back before the tick ends, too soon to be missed then.
     *
     * @param cube its position, counted in cubes
     */
    public static void cubeUnloading(@NotNull BlockPos cube) {
        CLIENT.unloading(cube::equals);
    }

    void apply(List<Change> changes) {
        for (Change change : changes) {
            MultimeshRecord record = change.record();
            if (record == null) {
                if (records.remove(change.id()) != null) remove.accept(change.id());
                continue;
            }
            records.put(change.id(), record);
            ResourceLocation model = new ResourceLocation(record.model());
            if (!known.test(model) && unknown.add(model)) {
                GTLog.logger.warn("No multimesh {} here: its machines are drawn as plain cubes", model);
            }
            put.accept(
                    change.id(),
                    new MultimeshHold(
                            record.controller(),
                            record.front(),
                            record.up(),
                            record.mirrored(),
                            model,
                            record.count(),
                            record.fitted()));
        }
    }

    /** Drops the records of the machines none of whose cubes the client still has. */
    void dropLeft() {
        if (records.isEmpty()) return;
        drop(record -> record.cubes().stream().noneMatch(loaded));
    }

    /**
     * Drops the records of the machines whose last cubes are going. A cube that is unloading may still count as
     * loaded.
     */
    void unloading(Predicate<BlockPos> leaving) {
        if (records.isEmpty()) return;
        drop(record -> record.cubes().stream().anyMatch(leaving)
                && record.cubes().stream().allMatch(cube -> leaving.test(cube) || !loaded.test(cube)));
    }

    private void drop(Predicate<MultimeshRecord> gone) {
        List<Long> left = new ArrayList<>();
        records.forEach((id, record) -> {
            if (gone.test(record)) left.add(id);
        });
        for (Long id : left) {
            records.remove(id);
            remove.accept(id);
        }
    }

    void forget() {
        records.clear();
        unknown.clear();
    }

    int size() {
        return records.size();
    }
}
