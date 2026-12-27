package gregtech.client.renderer.look;

import java.util.Map;
import java.util.Objects;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * A formed machine that is drawn from a model.
 *
 * @param controller where its controller is
 * @param front      the way the controller faces
 * @param upwards    its upwards facing, one of the four horizontal directions
 * @param flipped    whether it formed mirrored
 * @param model      the id of its model
 * @param count      how often the model's repeated piece is there
 * @param fitted     the class of the component in each place that holds one
 */
@SideOnly(Side.CLIENT)
public record MultimeshHold(
        BlockPos controller,
        EnumFacing front,
        EnumFacing upwards,
        boolean flipped,
        ResourceLocation model,
        int count,
        Map<String, String> fitted) {

    public MultimeshHold {
        controller = controller.toImmutable();
        Objects.requireNonNull(front, "front");
        if (upwards.getAxis().isVertical()) throw new IllegalArgumentException("no upwards facing " + upwards);
        Objects.requireNonNull(model, "model");
        fitted = Map.copyOf(fitted);
    }
}
