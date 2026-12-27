package gregtech.client.renderer.look;

import gregtech.api.metatileentity.multiblock.MultiblockControllerBase;
import gregtech.api.metatileentity.multiblock.MultimeshUse;
import gregtech.api.util.GTLog;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The model of one machine as a preview shows it: a hold that belongs to the preview alone and goes with it. It is
 * expanded again after the models were baked anew.
 */
@SideOnly(Side.CLIENT)
public final class MultimeshPreview {

    private static final Set<ResourceLocation> UNFORMED = ConcurrentHashMap.newKeySet();

    private static final Set<ResourceLocation> FAILED = ConcurrentHashMap.newKeySet();

    private final MultimeshCells owner;
    private final MultimeshHold hold;
    private final Set<BlockPos> blocks;
    private Map<BlockPos, MultimeshCell> cells = Map.of();
    private int bake = -1;

    MultimeshPreview(MultimeshCells owner, MultimeshHold hold, Set<BlockPos> blocks) {
        this.owner = owner;
        this.hold = hold;
        this.blocks = Set.copyOf(blocks);
    }

    /**
     * Forms the controller of a preview and reads from it what a formed machine is drawn with.
     *
     * @param controller the controller standing in the preview's world, with the whole structure around it
     * @param blocks     the positions of the structure's blocks
     * @return what to show, or {@code null} for a machine that names no model, whose structure does not form or whose forming
     *         fails
     */
    @Nullable
    public static MultimeshPreview of(@NotNull MultiblockControllerBase controller, @NotNull Set<BlockPos> blocks) {
        ResourceLocation model = controller.getMultimesh();
        if (model == null) return null;
        try {
            controller.checkStructurePattern();
        } catch (RuntimeException failure) {
            // an addon may expect a real world while forming: that costs the model, not the page
            try {
                controller.invalidateStructure();
            } catch (RuntimeException e) {
                failure.addSuppressed(e);
            }
            if (FAILED.add(model)) {
                GTLog.logger.error(
                        "Forming {} in a preview failed, it is shown as its blocks instead of multimesh {}",
                        controller.metaTileEntityId,
                        model,
                        failure);
            }
            return null;
        }
        if (!controller.isStructureFormed()) {
            if (UNFORMED.add(model)) {
                GTLog.logger.info(
                        "A preview of multimesh {} does not form and is shown as its blocks: {}",
                        model,
                        controller.metaTileEntityId);
            }
            return null;
        }
        Map<String, String> fitted = new HashMap<>();
        controller.getMultimeshFitted().forEach((place, component) -> {
            if (place != null && !place.isEmpty() && component != null && !component.isEmpty()) {
                fitted.put(place, component);
            }
        });
        return MultimeshCells.preview(
                new MultimeshHold(
                        controller.getPos(),
                        controller.getFrontFacing(),
                        controller.getUpwardsFacing(),
                        controller.isFlipped(),
                        model,
                        controller.getMultimeshCount(),
                        fitted),
                blocks);
    }

    /**
     * @return whether there is a model to show: one that is loaded and whose block map is this structure, on a server
     *         that uses models. A page outlives its server, so this is asked anew each time.
     */
    public boolean shows() {
        return !cells().isEmpty();
    }

    MultimeshHold hold() {
        return hold;
    }

    Map<BlockPos, MultimeshCell> cells() {
        if (!MultimeshUse.onClient()) return Map.of();
        int now = owner.baked();
        if (bake != now) {
            cells = owner.previewCells(hold, blocks);
            bake = now;
        }
        return cells;
    }
}
