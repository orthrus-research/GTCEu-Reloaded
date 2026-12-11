package gregtech.integration.cubicchunks;

import gregtech.api.util.world.LoadedWorld;
import io.github.opencubicchunks.cubicchunks.api.world.ICubeProviderServer;
import io.github.opencubicchunks.cubicchunks.api.world.ICubicWorld;
import io.github.opencubicchunks.cubicchunks.api.world.ICubicWorldServer;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Answers for the cubes of a cubic world: which worlds are cubic, and how a cube that was saved is brought in without
 * making a cube that was not. Nothing may name this class before asking for the mod that makes worlds cubic.
 */
public final class SavedCubes implements LoadedWorld.Cubes {

    // The cubic world answers for the cubes players watch from the build that added those questions on. The mod
    // file this compiles against may be from before it, so they are looked up by name; where the world in use cannot
    // answer, the column answers as it did.
    private static final @Nullable MethodHandle CUBE_WATCHED =
            question("isCubeWatched", MethodType.methodType(boolean.class, int.class, int.class, int.class));
    private static final @Nullable MethodHandle PLAYER_WATCHING = question(
            "isPlayerWatchingCube",
            MethodType.methodType(boolean.class, EntityPlayerMP.class, int.class, int.class, int.class));

    private static @Nullable MethodHandle question(String name, MethodType type) {
        try {
            return MethodHandles.publicLookup().findVirtual(ICubicWorldServer.class, name, type);
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    @Override
    public boolean isCubic(@NotNull World world) {
        return CubeBorderEvents.isCubic(world);
    }

    @Override
    public boolean loadSaved(@NotNull World world, @NotNull BlockPos pos) {
        return bring(world, pos, ICubeProviderServer.Requirement.LOAD);
    }

    @Override
    public boolean make(@NotNull World world, @NotNull BlockPos pos) {
        // a cube is whole, with its ores in it, only when it is populated and lit
        return bring(world, pos, ICubeProviderServer.Requirement.LIGHT);
    }

    private static boolean bring(World world, BlockPos pos, ICubeProviderServer.Requirement upTo) {
        if (!(world instanceof ICubicWorldServer cubic)) return world.isBlockLoaded(pos);
        return cubic.getCubeCache().getCube(pos.getX() >> 4, pos.getY() >> 4, pos.getZ() >> 4, upTo) != null;
    }

    @Override
    public boolean isWatched(@NotNull World world, @NotNull BlockPos pos) {
        if (!(world instanceof WorldServer server)) return true;
        if (CUBE_WATCHED != null && world instanceof ICubicWorldServer cubic) {
            try {
                return (boolean) CUBE_WATCHED.invokeExact(cubic, pos.getX() >> 4, pos.getY() >> 4, pos.getZ() >> 4);
            } catch (Throwable e) {
                throw new IllegalStateException("The cubic world could not say whether a cube is watched", e);
            }
        }
        return server.getPlayerChunkMap().contains(pos.getX() >> 4, pos.getZ() >> 4);
    }

    @Override
    public boolean isWatchedBy(@NotNull EntityPlayerMP player, @NotNull BlockPos pos) {
        WorldServer world = player.getServerWorld();
        if (PLAYER_WATCHING != null && world instanceof ICubicWorldServer cubic) {
            try {
                return (boolean)
                        PLAYER_WATCHING.invokeExact(cubic, player, pos.getX() >> 4, pos.getY() >> 4, pos.getZ() >> 4);
            } catch (Throwable e) {
                throw new IllegalStateException("The cubic world could not say whether a player watches a cube", e);
            }
        }
        return world.getPlayerChunkMap().isPlayerWatchingChunk(player, pos.getX() >> 4, pos.getZ() >> 4);
    }

    @Override
    public int minHeight(@NotNull World world) {
        return world instanceof ICubicWorld cubic ? cubic.getMinHeight() : 0;
    }

    @Override
    public int maxHeight(@NotNull World world) {
        return world instanceof ICubicWorld cubic ? cubic.getMaxHeight() : world.getHeight();
    }
}
