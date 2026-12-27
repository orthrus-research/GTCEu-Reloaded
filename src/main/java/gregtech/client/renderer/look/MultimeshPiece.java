package gregtech.client.renderer.look;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/** A set of cells of a machine with what they draw, in the coordinates of the machine. */
@SideOnly(Side.CLIENT)
record MultimeshPiece(
        Map<CellKind, List<BlockPos>> cells,
        List<MultimeshGroup> body,
        List<MultimeshPart> moving,
        List<MultimeshPoint> points) {

    /** What stands in a cell. */
    enum CellKind {
        SLICE,
        OWN,
        HATCH,
        OPEN,
        AIR;

        /** @return whether the block there draws faces of the file */
        boolean drawn() {
            return this == SLICE || this == OPEN;
        }

        /** @return whether the block there stops the light */
        boolean closed() {
            return this == SLICE || this == OWN || this == HATCH;
        }
    }

    MultimeshPiece turned(MultimeshTurn turn) {
        Map<CellKind, List<BlockPos>> turned = new EnumMap<>(CellKind.class);
        cells.forEach(
                (kind, list) -> turned.put(kind, list.stream().map(turn::vector).toList()));
        return new MultimeshPiece(
                Collections.unmodifiableMap(turned),
                body.stream().map(group -> group.turned(turn)).toList(),
                moving.stream().map(part -> part.turned(turn)).toList(),
                points.stream().map(point -> point.turned(turn)).toList());
    }
}
