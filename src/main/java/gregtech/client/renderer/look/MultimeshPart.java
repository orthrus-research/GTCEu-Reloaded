package gregtech.client.renderer.look;

import java.util.List;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.Nullable;

/**
 * A part that moves. Its faces show it at fraction 0.
 *
 * @param parent the earlier part of the same piece that carries it, or {@code null}
 * @param light  the cell it takes its light from
 */
@SideOnly(Side.CLIENT)
record MultimeshPart(
        String name, @Nullable String parent, BlockPos light, MultimeshMotion motion, List<MultimeshGroup> groups) {

    MultimeshPart turned(MultimeshTurn turn) {
        return new MultimeshPart(
                name,
                parent,
                turn.vector(light),
                motion.turned(turn),
                groups.stream().map(group -> group.turned(turn)).toList());
    }
}
