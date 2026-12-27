package gregtech.client.renderer.look;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.Nullable;

/**
 * The model of a machine built from many blocks, as an {@code orthrus:multimesh/1} file holds it: its controller in the
 * cell (0, 0, 0), facing north. {@link MultimeshReader} reads and checks files; {@link Multimeshes} logs the bad ones.
 *
 * @param values  the names of the numbers the machine's code gives
 * @param places  the names of its places for components
 * @param classes the names of the classes of component its faces ask for
 * @param tanks   the names of the tanks whose fluid its materials show
 * @param points  the names of its points
 */
@SideOnly(Side.CLIENT)
record MultimeshFile(
        List<String> values,
        List<String> places,
        List<String> classes,
        List<String> tanks,
        List<String> points,
        Map<String, MultimeshMaterial> materials,
        Map<String, MultimeshPiece> pieces,
        List<MultimeshSize> sizes) {

    static final String FORMAT = "orthrus:multimesh/1";

    private static final List<EnumFacing> SIDES = List.of(
            EnumFacing.WEST, EnumFacing.EAST, EnumFacing.DOWN, EnumFacing.UP, EnumFacing.NORTH, EnumFacing.SOUTH);

    private static final Comparator<MultimeshHanded> BY_PLACE = Comparator.<MultimeshHanded>comparingInt(
                    handed -> handed.cell().getX())
            .thenComparingInt(handed -> handed.cell().getY())
            .thenComparingInt(handed -> handed.cell().getZ())
            .thenComparingInt(handed -> SIDES.indexOf(handed.side()));

    /** @return the machine at a count, or {@code null} where no size covers that count */
    @Nullable
    MultimeshMachine at(int count) {
        for (MultimeshSize size : sizes) {
            if (count >= size.low() && count <= size.high()) return at(size, count);
        }
        return null;
    }

    private MultimeshMachine at(MultimeshSize size, int count) {
        List<MultimeshPlaced> placed = new ArrayList<>();
        BlockPos step = size.step() == null ? BlockPos.ORIGIN : size.step();
        BlockPos after = BlockPos.ORIGIN;
        for (String name : size.pieces()) {
            MultimeshPiece piece = pieces.get(name);
            if (name.equals(size.repeat())) {
                for (int copy = 0; copy < count; copy++) {
                    placed.add(new MultimeshPlaced(name, piece, times(step, copy)));
                }
                after = times(step, count);
            } else {
                placed.add(new MultimeshPlaced(name, piece, after));
            }
        }
        Map<BlockPos, MultimeshPiece.CellKind> cells = new LinkedHashMap<>();
        for (MultimeshPlaced one : placed) {
            one.piece().cells().forEach((kind, list) -> {
                for (BlockPos cell : list) cells.put(cell.add(one.shift()), kind);
            });
        }
        List<MultimeshHanded> handed = new ArrayList<>();
        List<MultimeshPoint> marked = new ArrayList<>();
        for (MultimeshPlaced one : placed) {
            handed(one, handed);
            for (MultimeshPoint point : one.piece().points()) marked.add(point.shifted(one.shift()));
        }
        handed.sort(BY_PLACE);
        return new MultimeshMachine(
                count,
                Collections.unmodifiableMap(cells),
                List.copyOf(placed),
                List.copyOf(handed),
                List.copyOf(marked));
    }

    /** Adds the casing faces of a piece that are a whole side of their cell, and are drawn whatever the state. */
    private void handed(MultimeshPlaced one, List<MultimeshHanded> into) {
        for (MultimeshGroup group : one.piece().body()) {
            if (group.stateGroup()) continue;
            group.faces().forEach((material, faces) -> {
                if (!materials.get(material).casing()) return;
                for (MultimeshFace face : faces) {
                    EnumFacing side = face.side();
                    if (side != null) into.add(new MultimeshHanded(group.cell().add(one.shift()), side));
                }
            });
        }
    }

    private static BlockPos times(BlockPos step, int count) {
        return new BlockPos(step.getX() * count, step.getY() * count, step.getZ() * count);
    }

    /** @return this model as a machine draws it that stands the way of {@code turn}, about its controller's cell */
    MultimeshFile turned(MultimeshTurn turn) {
        Map<String, MultimeshPiece> turned = new LinkedHashMap<>();
        pieces.forEach((name, piece) -> turned.put(name, piece.turned(turn)));
        return new MultimeshFile(
                values,
                places,
                classes,
                tanks,
                points,
                materials,
                Collections.unmodifiableMap(turned),
                sizes.stream().map(size -> size.turned(turn)).toList());
    }
}
