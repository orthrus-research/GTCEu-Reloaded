package gregtech.api.pipenet;

import gregtech.api.GTValues;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

/** Gives the pipe graphs of each world their tick, and empties them when their world is unloaded. */
@EventBusSubscriber(modid = GTValues.MODID)
public final class PipeGraphEvents {

    private PipeGraphEvents() {}

    @SubscribeEvent
    public static void onWorldTick(TickEvent.WorldTickEvent event) {
        if (!event.world.isRemote && event.phase == TickEvent.Phase.START) WorldPipeGraphs.tick(event.world);
    }

    @SubscribeEvent
    public static void onWorldUnload(WorldEvent.Unload event) {
        if (!event.getWorld().isRemote) WorldPipeGraphs.unload(event.getWorld());
    }
}
