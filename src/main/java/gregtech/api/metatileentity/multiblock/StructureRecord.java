package gregtech.api.metatileentity.multiblock;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What the {@link StructureRegister} knows of one formed machine. A record never changes; a machine that does is
 * given a new one with the same {@link #id}.
 * <p>
 * The blocks it owns are grouped by cube: each entry of {@link #cells} is keyed by the position of a cube, in cubes,
 * and holds the {@link #cellIndex indices} of the owned positions in it, in ascending order. The arrays must not be
 * changed.
 *
 * @param id         a number that only counts up, so also the order in which the machines formed
 * @param controller where the controller stands
 * @param machine    the registry name of the controller
 * @param front      the controller's front
 * @param up         the controller's upwards facing
 * @param mirrored   whether the structure formed mirrored
 * @param count      {@link MultiblockControllerBase#getMultimeshCount()}
 * @param model      the name of the model, empty for a machine without one
 * @param fitted     the class of the component fitted in each place that holds one
 * @param cells      the owned positions
 */
public record StructureRecord(
        long id,
        @NotNull BlockPos controller,
        @NotNull String machine,
        @NotNull EnumFacing front,
        @NotNull EnumFacing up,
        boolean mirrored,
        int count,
        @NotNull String model,
        @NotNull Map<String, String> fitted,
        @NotNull Map<BlockPos, short[]> cells) {

    public StructureRecord {
        controller = controller.toImmutable();
        fitted = Collections.unmodifiableMap(new TreeMap<>(fitted));
        cells = Collections.unmodifiableMap(cells);
    }

    /** @return the position of the cube a block is in, counted in cubes */
    public static @NotNull BlockPos cubeOf(@NotNull BlockPos pos) {
        return new BlockPos(pos.getX() >> 4, pos.getY() >> 4, pos.getZ() >> 4);
    }

    /** @return where in its cube a block is, from 0 to 4095 */
    public static short cellIndex(@NotNull BlockPos pos) {
        return (short) ((pos.getX() & 15) << 8 | (pos.getY() & 15) << 4 | pos.getZ() & 15);
    }

    /** @return the block at an index of a cube */
    public static @NotNull BlockPos cellPos(@NotNull BlockPos cube, short index) {
        return new BlockPos(
                (cube.getX() << 4) + (index >> 8 & 15),
                (cube.getY() << 4) + (index >> 4 & 15),
                (cube.getZ() << 4) + (index & 15));
    }

    /** @return the positions grouped as {@link #cells} has them */
    public static @NotNull Map<BlockPos, short[]> group(@NotNull Collection<BlockPos> positions) {
        Map<BlockPos, List<Short>> byCube = new HashMap<>();
        for (BlockPos pos : positions) {
            byCube.computeIfAbsent(cubeOf(pos), cube -> new ArrayList<>()).add(cellIndex(pos));
        }
        Map<BlockPos, short[]> grouped = new HashMap<>();
        byCube.forEach((cube, indices) -> {
            short[] sorted = new short[indices.size()];
            for (int i = 0; i < sorted.length; i++) sorted[i] = indices.get(i);
            Arrays.sort(sorted);
            grouped.put(cube, sorted);
        });
        return grouped;
    }

    /**
     * @param except indices of the cube to pass over, or null
     * @return the first of the given positions that this record owns, or null
     */
    @Nullable
    BlockPos firstShared(@NotNull BlockPos cube, short @NotNull [] indices, short @Nullable [] except) {
        short[] owned = this.cells.get(cube);
        if (owned == null) return null;
        for (short index : indices) {
            if (Arrays.binarySearch(owned, index) >= 0 && (except == null || Arrays.binarySearch(except, index) < 0)) {
                return cellPos(cube, index);
            }
        }
        return null;
    }

    public boolean owns(@NotNull BlockPos pos) {
        short[] owned = this.cells.get(cubeOf(pos));
        return owned != null && Arrays.binarySearch(owned, cellIndex(pos)) >= 0;
    }

    /** @return whether this record says the same of its machine as another, the ids and positions aside */
    boolean says(
            @NotNull String machine,
            @NotNull EnumFacing front,
            @NotNull EnumFacing up,
            boolean mirrored,
            int count,
            @NotNull String model,
            @NotNull Map<String, String> fitted,
            @NotNull Map<BlockPos, short[]> cells) {
        if (!this.machine.equals(machine)
                || this.front != front
                || this.up != up
                || this.mirrored != mirrored
                || this.count != count
                || !this.model.equals(model)
                || !this.fitted.equals(fitted)) {
            return false;
        }
        if (this.cells == cells) return true;
        if (!this.cells.keySet().equals(cells.keySet())) return false;
        return this.cells.entrySet().stream()
                .allMatch(entry -> Arrays.equals(entry.getValue(), cells.get(entry.getKey())));
    }

    /** @return whether this record says the same of its machine as another, the ids aside */
    boolean sameAs(@NotNull StructureRecord other) {
        return this.controller.equals(other.controller)
                && says(
                        other.machine,
                        other.front,
                        other.up,
                        other.mirrored,
                        other.count,
                        other.model,
                        other.fitted,
                        other.cells);
    }
}
