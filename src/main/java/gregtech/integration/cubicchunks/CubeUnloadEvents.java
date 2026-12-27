package gregtech.integration.cubicchunks;

import gregtech.client.renderer.look.MultimeshRecords;
import io.github.opencubicchunks.cubicchunks.api.world.CubeEvent;
import io.github.opencubicchunks.cubicchunks.api.world.ICube;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * Hands on that a client's cube unloads. Registered only on a client with the mod that makes worlds cubic; nothing
 * else may name this class before asking for that mod.
 */
@SideOnly(Side.CLIENT)
public final class CubeUnloadEvents {

    private CubeUnloadEvents() {}

    @SubscribeEvent
    public static void onCubeUnload(CubeEvent.Unload event) {
        if (event.getWorld() == null || !event.getWorld().isRemote) return;
        ICube cube = event.getCube();
        MultimeshRecords.cubeUnloading(new BlockPos(cube.getX(), cube.getY(), cube.getZ()));
    }
}
