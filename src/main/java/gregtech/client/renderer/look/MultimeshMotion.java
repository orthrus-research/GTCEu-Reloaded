package gregtech.client.renderer.look;

import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.Nullable;

/**
 * How a part moves.
 *
 * @param pivot   the point a turn or swing goes about and a stretch goes towards, in 1/1024 of a block, or
 *                {@code null} for a slide
 * @param axis    the direction of the axis of a turn, swing or stretch, or {@code null} for a slide; a stretch is along
 *                x, y or z, and the sign of its axis has no meaning
 * @param degrees how far a swing goes, and 0 for the others
 * @param amount  how far a slide goes, or {@code null} for the others
 * @param each    how much farther it goes for each of the count, zero where the file gives none, or {@code null} for the
 *                others
 */
@SideOnly(Side.CLIENT)
record MultimeshMotion(
        Kind kind,
        @Nullable BlockPos pivot,
        @Nullable BlockPos axis,
        int degrees,
        @Nullable BlockPos amount,
        @Nullable BlockPos each,
        MultimeshDriver driver) {

    enum Kind {
        TURN,
        SWING,
        SLIDE,
        STRETCH
    }

    MultimeshMotion turned(MultimeshTurn turn) {
        return new MultimeshMotion(
                kind,
                pivot == null ? null : turn.point(pivot.getX(), pivot.getY(), pivot.getZ()),
                axis == null ? null : turn.axis(axis),
                degrees,
                amount == null ? null : turn.vector(amount),
                each == null ? null : turn.vector(each),
                driver);
    }
}
