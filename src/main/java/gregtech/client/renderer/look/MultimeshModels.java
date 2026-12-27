package gregtech.client.renderer.look;

import gregtech.api.block.IMultimeshBlock;
import gregtech.api.util.GTLog;
import gregtech.api.util.Mods;
import gregtech.integration.cubicchunks.CubeUnloadEvents;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import net.minecraft.util.registry.IRegistry;
import net.minecraftforge.client.event.ModelBakeEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * Puts a {@link MultimeshCellModel} around the model of every block that can draw a slice, if a model is loaded. It
 * must be the outermost: the wrappers of connected textures go by the class of the model they find or are asked about.
 */
@SideOnly(Side.CLIENT)
public final class MultimeshModels {

    private static boolean registered;
    /** The states whose models are wrapped since the last bake. */
    private static volatile Set<IBlockState> wrapped = Set.of();

    private MultimeshModels() {}

    /** Listens to the bakes of the block models from now on. */
    public static void register() {
        if (registered) return;
        registered = true;
        MinecraftForge.EVENT_BUS.register(MultimeshModels.class);
        MinecraftForge.EVENT_BUS.register(MultimeshRecords.class);
        if (Mods.CubicChunks.isModLoaded()) MinecraftForge.EVENT_BUS.register(CubeUnloadEvents.class);
    }

    static boolean installed() {
        return !wrapped.isEmpty();
    }

    static boolean wraps(IBlockState state) {
        return wrapped.contains(state);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void wrap(ModelBakeEvent event) {
        Set<IBlockState> states = new HashSet<>();
        if (!Multimeshes.catalogs().isEmpty()) {
            IRegistry<ModelResourceLocation, IBakedModel> models = event.getModelRegistry();
            Map<IBlockState, ModelResourceLocation> locations = event.getModelManager()
                    .getBlockModelShapes()
                    .getBlockStateMapper()
                    .putAllStateModelLocations();
            locations.forEach((state, location) -> {
                if (!(state.getBlock() instanceof IMultimeshBlock)) return;
                IBakedModel model = models.getObject(location);
                if (model == null) return;
                if (!(model instanceof MultimeshCellModel)) models.putObject(location, new MultimeshCellModel(model));
                states.add(state);
            });
            GTLog.logger.info("{} block states can draw the slices of multimeshes", states.size());
        }
        wrapped = Set.copyOf(states);
        MultimeshCells.rebaked();
    }

    @SubscribeEvent
    public static void forget(WorldEvent.Unload event) {
        if (event.getWorld() == Minecraft.getMinecraft().world) {
            MultimeshRecords.clear();
            MultimeshCells.clear();
        }
    }
}
