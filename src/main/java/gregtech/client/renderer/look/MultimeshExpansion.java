package gregtech.client.renderer.look;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.Nullable;

/** Works out what each block of a machine draws. */
@SideOnly(Side.CLIENT)
final class MultimeshExpansion {

    private final MultimeshHold hold;
    private final MultimeshCatalog catalog;
    private final MultimeshTurn turn;
    /** By the cell of the machine: the parts, the handed-over sides and the covered sides. */
    private final Map<BlockPos, List<MultimeshCatalog.Part>> parts = new HashMap<>();

    private final Map<BlockPos, Integer> handed = new HashMap<>();
    private final Map<BlockPos, Integer> covered = new HashMap<>();

    /** Whether the cells draw the idle state groups too, as where no controller does. */
    private final boolean idle;

    private MultimeshExpansion(MultimeshHold hold, MultimeshCatalog catalog, boolean idle) {
        this.idle = idle;
        this.hold = hold;
        this.catalog = catalog;
        this.turn = MultimeshTurn.of(hold.front(), hold.upwards(), hold.flipped());
    }

    /**
     * @return the cells of a machine by their place in the world, without those that hold air, or {@code null} if the
     *         model has no such size
     */
    @Nullable
    static Map<BlockPos, MultimeshCell> of(MultimeshHold hold, MultimeshCatalog catalog) {
        return of(hold, catalog, false);
    }

    /**
     * @param idle whether the cells also draw what a machine at rest shows, which in a world its controller draws
     * @see #of(MultimeshHold, MultimeshCatalog)
     */
    @Nullable
    static Map<BlockPos, MultimeshCell> of(MultimeshHold hold, MultimeshCatalog catalog, boolean idle) {
        MultimeshMachine machine = catalog.model().at(hold.count());
        return machine == null ? null : new MultimeshExpansion(hold, catalog, idle).expand(machine);
    }

    private Map<BlockPos, MultimeshCell> expand(MultimeshMachine machine) {
        for (MultimeshPlaced placed : machine.pieces()) {
            catalog.piece(placed.name())
                    .slices()
                    .forEach((cell, groups) -> groups.forEach(group -> draw(cell.add(placed.shift()), group)));
            if (idle) {
                for (MultimeshCatalog.Group group : catalog.piece(placed.name()).states()) {
                    if (group.when().states().contains(MultimeshCondition.State.IDLE)) {
                        draw(group.cell().add(placed.shift()), group);
                    }
                }
            }
            for (MultimeshGroup group : placed.piece().body()) {
                if (!group.stateGroup() && holds(group.when()))
                    sides(group, group.cell().add(placed.shift()));
            }
        }
        Map<BlockPos, MultimeshCell> cells = new LinkedHashMap<>();
        machine.cells().forEach((cell, kind) -> {
            if (kind == MultimeshPiece.CellKind.AIR) return;
            cells.put(
                    hold.controller().add(turn.vector(cell)),
                    new MultimeshCell(
                            hold.model(),
                            catalog,
                            cell,
                            turn,
                            kind,
                            List.copyOf(parts.getOrDefault(cell, List.of())),
                            handed.getOrDefault(cell, 0),
                            covered.getOrDefault(cell, 0)));
        });
        return cells;
    }

    private void draw(BlockPos cell, MultimeshCatalog.Group group) {
        if (!holds(group.when())) return;
        parts.computeIfAbsent(cell, at -> new ArrayList<>())
                .addAll(group.parts().stream()
                        .filter(part -> part.tank() == null)
                        .toList());
    }

    private boolean holds(@Nullable MultimeshCondition when) {
        return when == null || when.fits(hold.fitted());
    }

    private void sides(MultimeshGroup group, BlockPos cell) {
        group.faces().forEach((name, faces) -> {
            MultimeshMaterial material = catalog.model().materials().get(name);
            boolean solid = !material.fluid()
                    && material.role() != LookSink.Surface.GLOW
                    && material.layer() == MultimeshMaterial.Layer.SOLID;
            if (!material.casing() && !solid) return;
            for (MultimeshFace face : faces) {
                EnumFacing side = face.side();
                if (side == null) continue;
                BlockPos turned = turn.vector(new BlockPos(side.getDirectionVec()));
                int bit = 1
                        << EnumFacing.getFacingFromVector(turned.getX(), turned.getY(), turned.getZ())
                                .getIndex();
                if (material.casing()) handed.merge(cell, bit, (a, b) -> a | b);
                covered.merge(cell, bit, (a, b) -> a | b);
            }
        });
    }
}
