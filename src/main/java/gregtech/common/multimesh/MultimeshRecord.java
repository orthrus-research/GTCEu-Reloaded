package gregtech.common.multimesh;

import gregtech.api.metatileentity.multiblock.StructureRecord;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import org.jetbrains.annotations.NotNull;

/**
 * What a client is told of a formed machine with a model: its {@link StructureRecord} without the positions. It says
 * which cubes the machine is in, so that a client can tell when it has none of them left.
 *
 * @param controller where the controller stands
 * @param front      the controller's front
 * @param up         the controller's upwards facing
 * @param mirrored   whether the structure formed mirrored
 * @param count      how often the model's repeated piece is there
 * @param model      the name of the model
 * @param fitted     the class of the component fitted in each place that holds one
 * @param cubes      the positions of the cubes with a block of the machine, counted in cubes
 */
public record MultimeshRecord(
        @NotNull BlockPos controller,
        @NotNull EnumFacing front,
        @NotNull EnumFacing up,
        boolean mirrored,
        int count,
        @NotNull String model,
        @NotNull Map<String, String> fitted,
        @NotNull Set<BlockPos> cubes) {

    /** The most a client takes of each part of a record, and so the most a server sends. */
    public static final int MAX_COUNT = 1024;

    public static final int MAX_MODEL_LENGTH = 256;
    public static final int MAX_FITTED = 64;
    public static final int MAX_PLACE_LENGTH = 64;
    public static final int MAX_CLASS_LENGTH = 128;
    public static final int MAX_CUBES = 512;
    /** How far from the controller's cube, in cubes, a cube of the machine may be: what a byte holds. */
    public static final int MAX_CUBE_DISTANCE = 127;

    public MultimeshRecord {
        controller = controller.toImmutable();
        fitted = Collections.unmodifiableMap(new TreeMap<>(fitted));
        cubes = Set.copyOf(cubes);
    }

    /** @return the record of a machine as a client is told of it */
    public static @NotNull MultimeshRecord of(@NotNull StructureRecord record) {
        return new MultimeshRecord(
                record.controller(),
                record.front(),
                record.up(),
                record.mirrored(),
                record.count(),
                record.model(),
                record.fitted(),
                record.cells().keySet());
    }

    /** @return why a client would refuse this record, or null if it takes it */
    public String fault() {
        if (model.isEmpty() || model.length() > MAX_MODEL_LENGTH) return "a model name of " + model.length();
        if (up.getAxis().isVertical()) return "an upwards facing of " + up;
        if (count < 0 || count > MAX_COUNT) return "a count of " + count;
        if (fitted.size() > MAX_FITTED) return fitted.size() + " fitted places";
        for (Map.Entry<String, String> entry : fitted.entrySet()) {
            if (entry.getKey().length() > MAX_PLACE_LENGTH || entry.getValue().length() > MAX_CLASS_LENGTH) {
                return "a fitted name that is too long";
            }
        }
        if (cubes.isEmpty() || cubes.size() > MAX_CUBES) return cubes.size() + " cubes";
        BlockPos home = StructureRecord.cubeOf(controller);
        for (BlockPos cube : cubes) {
            if (Math.abs(cube.getX() - home.getX()) > MAX_CUBE_DISTANCE
                    || Math.abs(cube.getY() - home.getY()) > MAX_CUBE_DISTANCE
                    || Math.abs(cube.getZ() - home.getZ()) > MAX_CUBE_DISTANCE) {
                return "a cube too far from the controller";
            }
        }
        return null;
    }
}
