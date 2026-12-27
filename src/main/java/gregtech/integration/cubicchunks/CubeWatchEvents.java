package gregtech.integration.cubicchunks;

import gregtech.api.metatileentity.multiblock.StructureRecord;
import gregtech.common.multimesh.MultimeshSync;
import io.github.opencubicchunks.cubicchunks.api.world.CubeWatchEvent;
import java.util.List;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * Hands on that a player was sent a cube. Registered only where the mod that makes worlds cubic is present; nothing
 * else may name this class before asking for that mod.
 */
public final class CubeWatchEvents {

    private CubeWatchEvents() {}

    @SubscribeEvent
    public static void onCubeWatch(CubeWatchEvent event) {
        EntityPlayerMP player = event.getPlayer();
        MultimeshSync.watched(
                player, List.of(StructureRecord.cubeOf(event.getCubePos().getMinBlockPos())));
    }
}
