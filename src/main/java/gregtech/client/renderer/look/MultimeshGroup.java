package gregtech.client.renderer.look;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.Nullable;

/**
 * Faces drawn together.
 *
 * @param cell  the block that draws them, or {@code null} in a moving part
 * @param when  when they are drawn, or {@code null} for always
 * @param faces the faces of each material
 */
@SideOnly(Side.CLIENT)
record MultimeshGroup(
        @Nullable BlockPos cell, @Nullable MultimeshCondition when, Map<String, List<MultimeshFace>> faces) {

    /** @return whether this is a group of a body that the controller draws, since it names states */
    boolean stateGroup() {
        return cell != null && when != null && when.states() != null;
    }

    /** @return this state group with the light cell of each face, its own cell being {@code open} or not */
    MultimeshGroup lit(boolean open) {
        Map<String, List<MultimeshFace>> lit = new LinkedHashMap<>();
        faces.forEach((material, list) -> lit.put(
                material,
                list.stream()
                        .map(face -> new MultimeshFace(face.corners(), face.lightCell(open)))
                        .toList()));
        return new MultimeshGroup(cell, when, Collections.unmodifiableMap(lit));
    }

    /** @return how many faces the group holds */
    int size() {
        return faces.values().stream().mapToInt(List::size).sum();
    }

    MultimeshGroup turned(MultimeshTurn turn) {
        Map<String, List<MultimeshFace>> turned = new LinkedHashMap<>();
        faces.forEach((material, list) -> {
            List<MultimeshFace> each = new ArrayList<>(list.size());
            for (MultimeshFace face : list) each.add(face.turned(turn));
            turned.put(material, List.copyOf(each));
        });
        return new MultimeshGroup(cell == null ? null : turn.vector(cell), when, Collections.unmodifiableMap(turned));
    }
}
