package gregtech.common.multimesh;

import gregtech.api.metatileentity.multiblock.MultimeshUse;
import gregtech.api.metatileentity.multiblock.StructureRecord;
import gregtech.api.metatileentity.multiblock.StructureRegister;
import gregtech.api.util.world.LoadedWorld;
import gregtech.core.network.internal.NetworkHandler;
import gregtech.core.network.packets.PacketMultimeshes;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.event.world.ChunkWatchEvent;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Tells clients of the formed machines they can see: a {@link MultimeshFeed} for each world of the server. */
public final class MultimeshSync {

    /** A world's feed, with the register it listens to. */
    record Listening(
            @NotNull MultimeshFeed<EntityPlayerMP> feed,
            @NotNull StructureRegister register) {}

    private static final Map<World, Listening> LISTENING = new HashMap<>();

    private MultimeshSync() {}

    @SubscribeEvent
    public static void onWorldTick(TickEvent.WorldTickEvent event) {
        if (!(event.world instanceof WorldServer world)) return;
        if (event.phase == TickEvent.Phase.START) {
            Listening listening = listening(world);
            if (listening != null) listening.feed().startTick();
        } else {
            Listening listening = LISTENING.get(world);
            if (listening != null) listening.feed().endTick((player, changes) -> send(world, player, changes));
        }
    }

    /**
     * A world's register can outlive it, as the worlds of a server share their data storage: the feed stops listening
     * here.
     */
    @SubscribeEvent
    public static void onWorldUnload(WorldEvent.Unload event) {
        World world = event.getWorld();
        // a client's world unloads on another thread, and has no feed
        if (world.isRemote) return;
        Listening gone = LISTENING.remove(world);
        if (gone != null) gone.register().removeListener(gone.feed());
    }

    /** A player of a world that loads in columns has been sent one; a cubic world tells of its cubes. */
    @SubscribeEvent
    public static void onChunkWatch(ChunkWatchEvent.Watch event) {
        EntityPlayerMP player = event.getPlayer();
        List<BlockPos> column = column(player.getServerWorld(), event.getChunkInstance().x, event.getChunkInstance().z);
        if (!column.isEmpty()) watched(player, column);
    }

    /** @return the cubes a sent column brings with it: none in a world that sends its cubes by themselves */
    static @NotNull List<BlockPos> column(@NotNull World world, int x, int z) {
        List<BlockPos> column = new ArrayList<>();
        if (LoadedWorld.isCubic(world)) return column;
        for (int y = 0; y < world.getHeight() >> 4; y++) {
            column.add(new BlockPos(x, y, z));
        }
        return column;
    }

    /**
     * A player has been sent cubes of their world.
     *
     * @param cubes their positions, counted in cubes
     */
    public static void watched(@NotNull EntityPlayerMP player, @NotNull Collection<BlockPos> cubes) {
        Listening listening = listening(player.getServerWorld());
        if (listening == null) return;
        Set<StructureRecord> found = new LinkedHashSet<>();
        for (BlockPos cube : cubes) {
            found.addAll(listening.register().standingInCube(cube));
        }
        if (!found.isEmpty()) listening.feed().watched(player, found);
    }

    /** @return the feed of a world, listening to its register from the first call, or null for a world without one and on
     *         a server without models, where nobody is told of any */
    static @Nullable Listening listening(@NotNull World world) {
        if (!MultimeshUse.onServer()) return null;
        Listening listening = LISTENING.get(world);
        if (listening != null) return listening;
        StructureRegister register = StructureRegister.get(world);
        if (register == null) return null;
        listening = new Listening(new MultimeshFeed<>(cubes -> watchers(world, cubes)), register);
        register.addListener(listening.feed());
        LISTENING.put(world, listening);
        return listening;
    }

    private static List<EntityPlayerMP> watchers(World world, Set<BlockPos> cubes) {
        List<EntityPlayerMP> players = new ArrayList<>();
        for (EntityPlayer player : world.playerEntities) {
            if (player instanceof EntityPlayerMP serverPlayer) players.add(serverPlayer);
        }
        return watching(players, cubes, LoadedWorld::isWatchedBy);
    }

    /**
     * @param cubes   positions counted in cubes
     * @param watches whether a player watches the cube with its lowest corner at a position
     * @return the players watching any of the cubes, each once
     */
    static <P> @NotNull List<P> watching(
            @NotNull List<P> players, @NotNull Set<BlockPos> cubes, @NotNull BiPredicate<P, BlockPos> watches) {
        List<P> watching = new ArrayList<>();
        for (P player : players) {
            for (BlockPos cube : cubes) {
                BlockPos corner = new BlockPos(cube.getX() << 4, cube.getY() << 4, cube.getZ() << 4);
                if (watches.test(player, corner)) {
                    watching.add(player);
                    break;
                }
            }
        }
        return watching;
    }

    /**
     * A player who has left, or gone to another world, is not sent what was heard of this one: the records reach them
     * there as they come to watch.
     */
    static boolean reaches(boolean disconnected, @NotNull World playerIn, @NotNull World world) {
        return !disconnected && playerIn == world;
    }

    /** @return the changes in lists no longer than one packet takes */
    static <T> @NotNull List<List<T>> packets(@NotNull List<T> changes, int most) {
        List<List<T>> packets = new ArrayList<>();
        for (int from = 0; from < changes.size(); from += most) {
            packets.add(changes.subList(from, Math.min(from + most, changes.size())));
        }
        return packets;
    }

    private static void send(WorldServer world, EntityPlayerMP player, List<PacketMultimeshes.Change> changes) {
        if (!reaches(player.hasDisconnected(), player.world, world)) return;
        for (List<PacketMultimeshes.Change> packet : packets(changes, PacketMultimeshes.MAX_CHANGES)) {
            NetworkHandler.getInstance().sendTo(new PacketMultimeshes(world.provider.getDimension(), packet), player);
        }
    }
}
