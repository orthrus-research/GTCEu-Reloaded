package gregtech.client.renderer.look;

import java.util.List;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.Nullable;

/**
 * The pieces of a machine over a range of its count.
 *
 * @param repeat the one of the pieces that stands once for each of the count, or {@code null}
 * @param step   the cells from one copy to the next, or {@code null} with {@code repeat}
 */
@SideOnly(Side.CLIENT)
record MultimeshSize(
        int low,
        int high,
        List<String> pieces,
        @Nullable String repeat,
        @Nullable BlockPos step) {

    MultimeshSize turned(MultimeshTurn turn) {
        return new MultimeshSize(low, high, pieces, repeat, step == null ? null : turn.vector(step));
    }
}
