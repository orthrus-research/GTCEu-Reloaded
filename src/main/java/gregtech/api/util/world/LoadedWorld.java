package gregtech.api.util.world;

import net.minecraft.block.state.IBlockState;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Reads of the world that never load it.
 * <p>
 * On the server the game answers a read of a part of the world that is not loaded by loading it, and by generating
 * it where it was never made. A machine that looks around itself as it runs would bring that part in every time it
 * looked and keep it from ever unloading. The world loads in cubes of sixteen blocks a side where it is cubic, so a
 * machine has such a border above and below it as well as beside it.
 * <p>
 * What is not loaded is unknown, which is neither air nor absent: a caller that gets no answer here keeps what it knew
 * and looks again later.
 */
public final class LoadedWorld {

    /** What a cubic world answers for its cubes, told by whoever knows the mod that makes worlds cubic. */
    public interface Cubes {

        /** @return whether the world loads and unloads in cubes */
        boolean isCubic(@NotNull World world);

        /**
         * Loads the cube a position lies in if it is saved, and leaves a cube that was never made unmade.
         *
         * @return whether the cube is loaded now
         */
        boolean loadSaved(@NotNull World world, @NotNull BlockPos pos);

        /**
         * Brings in the cube a position lies in, and makes it in full where it was never made.
         *
         * @return whether the cube is loaded now
         */
        boolean make(@NotNull World world, @NotNull BlockPos pos);

        /** @return the height of the lowest block the world can hold, as the world is set up now */
        int minHeight(@NotNull World world);

        /** @return the height above the highest block the world can hold, as the world is set up now */
        int maxHeight(@NotNull World world);
    }

    private static @Nullable Cubes cubes;

    private LoadedWorld() {}

    /** Names the one that answers for cubic worlds. Without one every world loads in columns. */
    public static void setCubes(@Nullable Cubes cubes) {
        LoadedWorld.cubes = cubes;
    }

    /** @return whether the world loads and unloads in cubes of sixteen blocks a side */
    public static boolean isCubic(@NotNull World world) {
        Cubes cubes = LoadedWorld.cubes;
        return cubes != null && cubes.isCubic(world);
    }

    /**
     * @return whether reading the position leaves the world as it is: it is loaded, or lies outside the heights the
     *         world is built in, where every read is air, or the world is a client's, which loads nothing on a read
     */
    public static boolean isLoaded(@NotNull World world, @NotNull BlockPos pos) {
        return world.isRemote || world.isOutsideBuildHeight(pos) || world.isBlockLoaded(pos);
    }

    /**
     * Brings in the part of the world a position lies in if it was saved, for the few that must follow something a
     * player built to wherever it leads. A part that was never made is left unmade.
     *
     * @return whether the position can be read now without making the world there
     */
    public static boolean loadSaved(@NotNull World world, @NotNull BlockPos pos) {
        if (isLoaded(world, pos)) return true;
        Cubes cubes = LoadedWorld.cubes;
        if (cubes != null && cubes.isCubic(world)) return cubes.loadSaved(world, pos);
        int columnX = pos.getX() >> 4, columnZ = pos.getZ() >> 4;
        if (!world.getChunkProvider().isChunkGeneratedAt(columnX, columnZ)) return false;
        world.getChunkProvider().provideChunk(columnX, columnZ);
        return true;
    }

    /**
     * Brings in the part of the world a position lies in and makes it where it was never made, which is what a plain
     * read does. It is for a machine that works on the world it reaches and is allowed to make it; nothing that only
     * looks may call this.
     *
     * @return whether the position can be read now
     */
    public static boolean make(@NotNull World world, @NotNull BlockPos pos) {
        if (isLoaded(world, pos)) return true;
        Cubes cubes = LoadedWorld.cubes;
        if (cubes != null && cubes.isCubic(world)) return cubes.make(world, pos);
        world.getChunkProvider().provideChunk(pos.getX() >> 4, pos.getZ() >> 4);
        return true;
    }

    /**
     * The height of the lowest block the world can hold. A cubic world is as deep as it is set up to be, and that can
     * change between two runs of the game, so this is asked for where it is used and not kept.
     */
    public static int minHeight(@NotNull World world) {
        Cubes cubes = LoadedWorld.cubes;
        return cubes != null && cubes.isCubic(world) ? cubes.minHeight(world) : 0;
    }

    /**
     * The height above the highest block the world can hold. Like {@link #minHeight}, it is asked for where it is
     * used.
     */
    public static int maxHeight(@NotNull World world) {
        Cubes cubes = LoadedWorld.cubes;
        return cubes != null && cubes.isCubic(world) ? cubes.maxHeight(world) : world.getHeight();
    }

    /**
     * @return the block state at the position, or null where the world is not loaded
     */
    public static @Nullable IBlockState getState(@NotNull World world, @NotNull BlockPos pos) {
        return isLoaded(world, pos) ? world.getBlockState(pos) : null;
    }

    /**
     * @return the tile at the position, which is null where there is none and null where the world is not loaded; ask
     *         {@link #isLoaded} to tell the two apart
     */
    public static @Nullable TileEntity getTile(@NotNull World world, @NotNull BlockPos pos) {
        return isLoaded(world, pos) ? world.getTileEntity(pos) : null;
    }
}
