package gregtech.integration.cubicchunks;

import gregtech.api.metatileentity.LoadedBorders;
import gregtech.api.metatileentity.multiblock.StructureRegister;
import io.github.opencubicchunks.cubicchunks.api.world.CubeEvent;
import io.github.opencubicchunks.cubicchunks.api.world.ICube;
import io.github.opencubicchunks.cubicchunks.api.world.ICubeProvider;
import io.github.opencubicchunks.cubicchunks.api.world.ICubicWorld;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * Hands the loading and unloading of a cube on to the tiles that stand against it. Registered only where the mod
 * that makes worlds cubic is present; nothing else may name this class before asking for that mod.
 */
public final class CubeBorderEvents {

    private CubeBorderEvents() {}

    /** Whether a world loads and unloads in cubes. */
    public static boolean isCubic(World world) {
        return ((ICubicWorld) world).isCubicWorld();
    }

    @SubscribeEvent
    public static void onCubeLoad(CubeEvent.Load event) {
        cubeChanged(event, true);
    }

    @SubscribeEvent
    public static void onCubeUnload(CubeEvent.Unload event) {
        cubeChanged(event, false);
    }

    private static void cubeChanged(CubeEvent event, boolean loaded) {
        World world = event.getWorld();
        if (world == null) return;
        ICubeProvider cubes = ((ICubicWorld) world).getCubeCache();
        ICube cube = event.getCube();
        if (loaded) {
            StructureRegister register = StructureRegister.get(world);
            if (register != null) {
                register.cubeLoaded(cube.getX(), cube.getY(), cube.getZ(), cube.getTileEntityMap()::get);
            }
        }
        if (!loaded) LoadedBorders.unloading(cube.getTileEntityMap().values());
        LoadedBorders.cubeChanged(
                (x, y, z) -> {
                    ICube beside = cubes.getLoadedCube(x, y, z);
                    return beside == null ? null : beside.getTileEntityMap().values();
                },
                cube.getX(),
                cube.getY(),
                cube.getZ(),
                loaded);
    }
}
