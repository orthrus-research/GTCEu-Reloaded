package gregtech.integration.cubicchunks;

import gregtech.api.util.world.LoadedWorld;
import io.github.opencubicchunks.cubicchunks.api.world.ICubeProviderServer;
import io.github.opencubicchunks.cubicchunks.api.world.ICubicWorld;
import io.github.opencubicchunks.cubicchunks.api.world.ICubicWorldServer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.jetbrains.annotations.NotNull;

/**
 * Answers for the cubes of a cubic world: which worlds are cubic, and how a cube that was saved is brought in without
 * making a cube that was not. Nothing may name this class before asking for the mod that makes worlds cubic.
 */
public final class SavedCubes implements LoadedWorld.Cubes {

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
    public int minHeight(@NotNull World world) {
        return world instanceof ICubicWorld cubic ? cubic.getMinHeight() : 0;
    }

    @Override
    public int maxHeight(@NotNull World world) {
        return world instanceof ICubicWorld cubic ? cubic.getMaxHeight() : world.getHeight();
    }
}
