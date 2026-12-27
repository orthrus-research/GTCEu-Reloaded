package gregtech.common;

import gregtech.api.GTValues;
import gregtech.api.metatileentity.LoadedBorders;
import gregtech.api.metatileentity.multiblock.StructureRegister;
import gregtech.api.util.Mods;
import gregtech.integration.cubicchunks.CubeBorderEvents;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraftforge.event.world.ChunkEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * Hands the loading and unloading of a column on to the tiles that stand against it, in a world that loads whole
 * columns. A cubic world tells of its cubes one by one, which {@link CubeBorderEvents} hears.
 */
@EventBusSubscriber(modid = GTValues.MODID)
public final class LoadedBorderEvents {

    private LoadedBorderEvents() {}

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        columnChanged(event, true);
    }

    @SubscribeEvent
    public static void onChunkUnload(ChunkEvent.Unload event) {
        columnChanged(event, false);
    }

    private static void columnChanged(ChunkEvent event, boolean loaded) {
        World world = event.getWorld();
        if (world == null || Mods.CubicChunks.isModLoaded() && CubeBorderEvents.isCubic(world)) return;
        IChunkProvider columns = world.getChunkProvider();
        Chunk column = event.getChunk();
        if (loaded) {
            StructureRegister register = StructureRegister.get(world);
            if (register != null) {
                for (int y = 0; y < column.getEntityLists().length; y++) {
                    register.cubeLoaded(column.x, y, column.z, column.getTileEntityMap()::get);
                }
            }
        }
        if (!loaded) LoadedBorders.unloading(column.getTileEntityMap().values());
        LoadedBorders.columnChanged(
                (x, z) -> {
                    Chunk beside = columns.getLoadedChunk(x, z);
                    return beside == null ? null : beside.getTileEntityMap().values();
                },
                column.x,
                column.z,
                loaded);
    }
}
