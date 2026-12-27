package gregtech.client.renderer.look;

import java.util.List;
import java.util.Map;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * A multimesh at one count.
 *
 * @param cells  what stands in every cell of the machine
 * @param pieces every piece and copy, in order
 * @param handed the sides that blocks draw themselves, one for each face, by the x, y and z of the cell and then west,
 *               east, down, up, north and south
 * @param points the points in their cells of the machine, in the order of the pieces, the copies and the file
 */
@SideOnly(Side.CLIENT)
record MultimeshMachine(
        int count,
        Map<BlockPos, MultimeshPiece.CellKind> cells,
        List<MultimeshPlaced> pieces,
        List<MultimeshHanded> handed,
        List<MultimeshPoint> points) {}
