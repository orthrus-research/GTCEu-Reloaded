package gregtech.client.renderer.look;

import java.util.Map;
import java.util.Set;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.Nullable;

/**
 * When a group of faces is drawn: all that is given must hold.
 *
 * @param states the states the machine must be in one of, or {@code null} for any
 * @param place  the place that must hold a component, or {@code null}
 * @param type   the class that component must have, or {@code null} for any component
 * @param empty  the place that must hold nothing, or {@code null}
 */
@SideOnly(Side.CLIENT)
record MultimeshCondition(
        @Nullable Set<State> states,
        @Nullable String place,
        @Nullable String type,
        @Nullable String empty) {

    /** @return whether what is fitted allows the group, whatever the state */
    boolean fits(Map<String, String> fitted) {
        if (place != null) {
            String there = fitted.get(place);
            if (there == null || type != null && !type.equals(there)) return false;
        }
        return empty == null || !fitted.containsKey(empty);
    }

    /** What a formed machine does, in the order of {@link gregtech.api.metatileentity.multiblock.MultimeshState}. */
    enum State {
        IDLE,
        ACTIVE,
        PAUSED
    }
}
