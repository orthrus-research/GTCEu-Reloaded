package gregtech.api.look;

import gregtech.api.GTValues;
import java.util.Locale;
import net.minecraft.util.EnumFacing;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/**
 * The meshes a machine can be drawn from. The client provides them; where it has not, or a mesh's file is missing or
 * bad, a machine keeps its cube look.
 */
public final class MachineMeshes {

    /** Adds the looks of a mesh to a machine's look. */
    @FunctionalInterface
    public interface Source {

        /** @return whether the mesh was added: {@code false}, adding nothing, where it cannot be drawn */
        boolean add(
                @NotNull MachineLook.Builder look,
                @NotNull String mesh,
                @NotNull EnumFacing front,
                boolean active,
                boolean working,
                boolean frontCovered,
                boolean topCovered);
    }

    private static Source source = (look, mesh, front, active, working, frontCovered, topCovered) -> false;

    private MachineMeshes() {}

    @ApiStatus.Internal
    public static void provide(@NotNull Source provided) {
        source = provided;
    }

    /**
     * @return the name of the mesh a machine of a tier draws from, where each tier has its own: the mesh's name up to
     *         LV, and above it the name with the tier's
     */
    @ApiStatus.Internal
    public static @NotNull String tierName(@NotNull String mesh, int tier) {
        return tier <= GTValues.LV ? mesh : mesh + '_' + GTValues.VN[tier].toLowerCase(Locale.ROOT);
    }

    /**
     * Adds a mesh's parts in a state: a plate over its front or its top where something sits on that side or connects
     * to it, and the
     * opening where nothing does.
     *
     * @return whether the mesh was added: {@code false}, adding nothing, where it cannot be drawn
     */
    public static boolean add(
            @NotNull MachineLook.Builder look,
            @NotNull String mesh,
            @NotNull EnumFacing front,
            boolean active,
            boolean working,
            boolean frontCovered,
            boolean topCovered) {
        return source.add(look, mesh, front, active, working, frontCovered, topCovered);
    }
}
