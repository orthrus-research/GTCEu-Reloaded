package gregtech.client.renderer.look;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToDoubleFunction;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.Nullable;

/**
 * Where the moving parts of one formed machine are: its clocks and poses, the transform of each part and copy, and the
 * box that holds every pose. Lengths are in blocks from the low corner of the controller's cell, already turned as the
 * machine stands. Nothing here asks the game for anything, and {@link #pose} allocates nothing.
 */
@SideOnly(Side.CLIENT)
final class MultimeshAnimation {

    private static final double UNIT = 1024;
    private static final double TURN = 2 * Math.PI;
    /** Below this a stretched part draws nothing. */
    private static final double GONE = 1e-4;
    /** The ticks after coming into view in which a pose takes its state's place at once: the state may still be on its way. */
    private static final int SETTLING = 5;
    /** The share of the way to a new value that a part goes in one tick. */
    private static final double SMOOTH = 0.2;

    private static final double SNAP = 1.0 / 512;

    private final Part[] parts;
    /** {@code null} for a machine none of whose parts has a face. */
    private final double @Nullable [] box;

    private int age;

    /** One copy of one moving part. */
    static final class Part {

        final String piece;
        final MultimeshPart part;
        /** Which copy of its piece, from 0. */
        final int copy;
        /** Which of the piece's moving parts, in the file's order. */
        final int number;
        /** Where this copy stands. */
        final int shiftX, shiftY, shiftZ;

        @Nullable
        private final Part parent;

        private final MultimeshMotion motion;
        private final double pivotX, pivotY, pivotZ;
        private final double axisX, axisY, axisZ;
        private final double slideX, slideY, slideZ;
        private long ticks, ticksBefore;
        private double posed, posedBefore;
        /** The fraction of a part that follows the progress or a value, at the last two ticks. */
        private double level, levelBefore;

        /** The part's place now: three rows of four. */
        final double[] matrix = new double[12];
        /** What turns the directions of its faces, three rows of three; the results are not of length one. */
        final double[] normals = new double[9];
        /** How far the slides of the part and its parents move it. */
        private double movedX, movedY, movedZ;
        /** The place it takes its light from. */
        double lightX, lightY, lightZ;

        private boolean drawn;

        private Part(
                String piece,
                MultimeshPart part,
                int copy,
                int number,
                BlockPos shift,
                @Nullable Part parent,
                int count) {
            this.piece = piece;
            this.part = part;
            this.copy = copy;
            this.number = number;
            this.shiftX = shift.getX();
            this.shiftY = shift.getY();
            this.shiftZ = shift.getZ();
            this.parent = parent;
            this.motion = part.motion();
            BlockPos pivot = motion.pivot();
            pivotX = pivot == null ? 0 : pivot.getX() / UNIT + shiftX;
            pivotY = pivot == null ? 0 : pivot.getY() / UNIT + shiftY;
            pivotZ = pivot == null ? 0 : pivot.getZ() / UNIT + shiftZ;
            BlockPos axis = motion.axis();
            double length = axis == null
                    ? 1
                    : Math.sqrt(axis.getX() * (double) axis.getX()
                            + axis.getY() * (double) axis.getY()
                            + axis.getZ() * (double) axis.getZ());
            axisX = axis == null ? 0 : axis.getX() / length;
            axisY = axis == null ? 0 : axis.getY() / length;
            axisZ = axis == null ? 0 : axis.getZ() / length;
            BlockPos amount = motion.amount();
            BlockPos each = motion.each();
            slideX = amount == null ? 0 : (amount.getX() + count * (double) each.getX()) / UNIT;
            slideY = amount == null ? 0 : (amount.getY() + count * (double) each.getY()) / UNIT;
            slideZ = amount == null ? 0 : (amount.getZ() + count * (double) each.getZ()) / UNIT;
        }

        /** @return whether it has a place to be drawn at: a stretch that reaches no farther than its plane has none */
        boolean drawn() {
            return drawn;
        }

        /** @return the fraction of its motion, {@code partial} of a tick after the last but one */
        double fraction(float partial) {
            MultimeshDriver driver = motion.driver();
            return switch (driver.kind()) {
                case CLOCK -> {
                    double t = (ticksBefore + (ticks - ticksBefore) * (double) partial) / driver.ticks()
                            + (driver.phase() + copy * (double) driver.offset()) / UNIT;
                    yield motion.kind() == MultimeshMotion.Kind.TURN ? t : (1 - Math.cos(TURN * t)) / 2;
                }
                case POSE -> posedBefore + (posed - posedBefore) * partial;
                case PROGRESS -> {
                    double t = driver.ticks() * (levelBefore + (level - levelBefore) * partial);
                    yield motion.kind() == MultimeshMotion.Kind.TURN ? t : (1 - Math.cos(TURN * t)) / 2;
                }
                case VALUE -> levelBefore + (level - levelBefore) * partial;
            };
        }

        private void tick(
                MultimeshCondition.State state,
                boolean stopped,
                boolean settling,
                double progress,
                ToDoubleFunction<String> values) {
            MultimeshDriver driver = motion.driver();
            ticksBefore = ticks;
            posedBefore = posed;
            levelBefore = level;
            if (driver.kind() == MultimeshDriver.Kind.PROGRESS) {
                // the count is the machine's own, and holds by itself
                level = progress;
                if (settling || level < levelBefore && levelBefore - level > 0.5) levelBefore = level;
            } else if (driver.kind() == MultimeshDriver.Kind.VALUE) {
                double to = Math.min(1, Math.max(0, values.applyAsDouble(driver.name())));
                if (settling) {
                    level = levelBefore = to;
                } else if (!stopped) {
                    level = Math.abs(to - level) < SNAP ? to : level + (to - level) * SMOOTH;
                }
            } else if (driver.kind() == MultimeshDriver.Kind.CLOCK) {
                if (!stopped && driver.in().contains(state)) ticks++;
            } else if (driver.kind() == MultimeshDriver.Kind.POSE) {
                double to = driver.at().get(state) / UNIT;
                if (settling) {
                    posed = posedBefore = to;
                } else if (!stopped) {
                    double step = 1.0 / driver.ticks();
                    posed = Math.abs(to - posed) <= step ? to : posed + Math.copySign(step, to - posed);
                }
            }
        }

        private void pose(float partial) {
            double f = fraction(partial);
            double[] m = matrix;
            double[] n = normals;
            identity(m, n);
            drawn = true;
            double mx = 0, my = 0, mz = 0;
            switch (motion.kind()) {
                case TURN, SWING -> {
                    double angle = motion.kind() == MultimeshMotion.Kind.TURN
                            ? TURN * (f - Math.floor(f))
                            : Math.toRadians(motion.degrees()) * f;
                    rotation(m, n, angle);
                }
                case SLIDE -> {
                    mx = slideX * f;
                    my = slideY * f;
                    mz = slideZ * f;
                    m[3] = mx;
                    m[7] = my;
                    m[11] = mz;
                }
                case STRETCH -> {
                    if (f < GONE) {
                        drawn = false;
                        break;
                    }
                    // the axis is along x, y or z
                    int along = axisX != 0 ? 0 : axisY != 0 ? 1 : 2;
                    double pivot = along == 0 ? pivotX : along == 1 ? pivotY : pivotZ;
                    m[along * 4 + along] = f;
                    m[along * 4 + 3] = pivot * (1 - f);
                    n[along * 3 + along] = 1 / f;
                }
            }
            if (parent != null) {
                carry(parent.matrix, m);
                carryNormals(parent.normals, n);
                mx += parent.movedX;
                my += parent.movedY;
                mz += parent.movedZ;
            }
            movedX = mx;
            movedY = my;
            movedZ = mz;
            BlockPos light = part.light();
            lightX = light.getX() + shiftX + 0.5 + mx;
            lightY = light.getY() + shiftY + 0.5 + my;
            lightZ = light.getZ() + shiftZ + 0.5 + mz;
        }

        private static void identity(double[] m, double[] n) {
            for (int i = 0; i < 12; i++) m[i] = i % 5 == 0 ? 1 : 0;
            for (int i = 0; i < 9; i++) n[i] = i % 4 == 0 ? 1 : 0;
        }

        /** A right-handed turn about the axis through the pivot. */
        private void rotation(double[] m, double[] n, double angle) {
            double c = Math.cos(angle), s = Math.sin(angle), t = 1 - c;
            double x = axisX, y = axisY, z = axisZ;
            n[0] = t * x * x + c;
            n[1] = t * x * y - s * z;
            n[2] = t * x * z + s * y;
            n[3] = t * x * y + s * z;
            n[4] = t * y * y + c;
            n[5] = t * y * z - s * x;
            n[6] = t * x * z - s * y;
            n[7] = t * y * z + s * x;
            n[8] = t * z * z + c;
            for (int row = 0; row < 3; row++) {
                double a = n[row * 3], b = n[row * 3 + 1], d = n[row * 3 + 2];
                m[row * 4] = a;
                m[row * 4 + 1] = b;
                m[row * 4 + 2] = d;
                double pivot = row == 0 ? pivotX : row == 1 ? pivotY : pivotZ;
                m[row * 4 + 3] = pivot - (a * pivotX + b * pivotY + d * pivotZ);
            }
        }

        /** Makes {@code m} the own motion followed by the parent's. */
        private static void carry(double[] parent, double[] m) {
            for (int column = 0; column < 4; column++) {
                double x = m[column], y = m[4 + column], z = m[8 + column];
                for (int row = 0; row < 3; row++) {
                    m[row * 4 + column] = parent[row * 4] * x
                            + parent[row * 4 + 1] * y
                            + parent[row * 4 + 2] * z
                            + (column == 3 ? parent[row * 4 + 3] : 0);
                }
            }
        }

        private static void carryNormals(double[] parent, double[] n) {
            for (int column = 0; column < 3; column++) {
                double x = n[column], y = n[3 + column], z = n[6 + column];
                for (int row = 0; row < 3; row++) {
                    n[row * 3 + column] = parent[row * 3] * x + parent[row * 3 + 1] * y + parent[row * 3 + 2] * z;
                }
            }
        }

        /** Widens a box of low x, y, z and high x, y, z to all the places the own motion takes what is in it. */
        private void sweep(double[] box) {
            switch (motion.kind()) {
                case SLIDE -> {
                    double[] slide = {slideX, slideY, slideZ};
                    for (int k = 0; k < 3; k++) {
                        box[k] += Math.min(0, slide[k]);
                        box[k + 3] += Math.max(0, slide[k]);
                    }
                }
                case STRETCH -> {
                    int along = axisX != 0 ? 0 : axisY != 0 ? 1 : 2;
                    double pivot = along == 0 ? pivotX : along == 1 ? pivotY : pivotZ;
                    box[along] = Math.min(box[along], pivot);
                    box[along + 3] = Math.max(box[along + 3], pivot);
                }
                case TURN, SWING -> {
                    double end = motion.kind() == MultimeshMotion.Kind.TURN ? TURN : Math.toRadians(motion.degrees());
                    double[] swept = empty();
                    double[] pivot = {pivotX, pivotY, pivotZ};
                    double[] axis = {axisX, axisY, axisZ};
                    for (int corner = 0; corner < 8; corner++) {
                        double[] from = new double[3];
                        for (int k = 0; k < 3; k++) from[k] = box[(corner >> k & 1) * 3 + k] - pivot[k];
                        arc(swept, pivot, axis, from, end);
                    }
                    System.arraycopy(swept, 0, box, 0, 6);
                }
            }
        }

        /** Widens a box to the arc that a point goes from {@code from}, seen from the pivot, through the angle. */
        private static void arc(double[] box, double[] pivot, double[] axis, double[] from, double end) {
            double along = from[0] * axis[0] + from[1] * axis[1] + from[2] * axis[2];
            for (int k = 0; k < 3; k++) {
                int i = (k + 1) % 3, j = (k + 2) % 3;
                double centre = axis[k] * along;
                double cos = from[k] - centre;
                double sin = axis[i] * from[j] - axis[j] * from[i];
                // centre + cos * c + sin * s is farthest out where the angle points along (cos, sin), or against it
                double far = Math.atan2(sin, cos);
                for (double angle : new double[] {0, end, far, far + Math.PI}) {
                    double turned = angle < 0 ? angle + TURN : angle >= TURN && angle != end ? angle - TURN : angle;
                    if (turned > end) continue;
                    double at = pivot[k] + centre + cos * Math.cos(turned) + sin * Math.sin(turned);
                    box[k] = Math.min(box[k], at);
                    box[k + 3] = Math.max(box[k + 3], at);
                }
            }
        }
    }

    /**
     * @param machine the model at the machine's size, unturned
     * @param turn    how the machine stands
     * @param state   the state it is in as it comes into view
     */
    MultimeshAnimation(MultimeshMachine machine, MultimeshTurn turn, MultimeshCondition.State state) {
        List<Part> made = new ArrayList<>();
        Map<String, Integer> copies = new HashMap<>();
        Map<String, MultimeshPiece> turned = new HashMap<>();
        double[] all = empty();
        for (MultimeshPlaced placed : machine.pieces()) {
            int copy = copies.merge(placed.name(), 1, Integer::sum) - 1;
            MultimeshPiece piece =
                    turned.computeIfAbsent(placed.name(), name -> placed.piece().turned(turn));
            BlockPos shift = turn.vector(placed.shift());
            Map<String, Part> named = new HashMap<>();
            int number = 0;
            for (MultimeshPart moving : piece.moving()) {
                Part parent = moving.parent() == null ? null : named.get(moving.parent());
                Part part = new Part(placed.name(), moving, copy, number++, shift, parent, machine.count());
                named.put(moving.name(), part);
                made.add(part);
                MultimeshDriver driver = part.motion.driver();
                if (driver.kind() == MultimeshDriver.Kind.POSE) {
                    part.posed = part.posedBefore = driver.at().get(state) / UNIT;
                }
                join(all, sweptBox(part));
            }
        }
        this.parts = made.toArray(Part[]::new);
        this.box = all[0] > all[3] ? null : all;
    }

    /** @return the box of everywhere a part's faces can be, empty for a part without faces */
    private static double[] sweptBox(Part part) {
        double[] box = empty();
        for (MultimeshGroup group : part.part.groups()) {
            for (List<MultimeshFace> faces : group.faces().values()) {
                for (MultimeshFace face : faces) {
                    for (MultimeshFace.Corner corner : face.corners()) {
                        double[] at = {
                            corner.x() / UNIT + part.shiftX,
                            corner.y() / UNIT + part.shiftY,
                            corner.z() / UNIT + part.shiftZ
                        };
                        for (int k = 0; k < 3; k++) {
                            box[k] = Math.min(box[k], at[k]);
                            box[k + 3] = Math.max(box[k + 3], at[k]);
                        }
                    }
                }
            }
        }
        if (box[0] > box[3]) return box;
        for (Part moves = part; moves != null; moves = moves.parent) moves.sweep(box);
        return box;
    }

    private static double[] empty() {
        double none = Double.POSITIVE_INFINITY;
        return new double[] {none, none, none, -none, -none, -none};
    }

    private static void join(double[] box, double[] more) {
        for (int k = 0; k < 3; k++) {
            box[k] = Math.min(box[k], more[k]);
            box[k + 3] = Math.max(box[k + 3], more[k + 3]);
        }
    }

    /** Takes the clocks and poses of the same parts from before the machine changed its size or its models. */
    void takeOver(MultimeshAnimation before) {
        for (Part part : parts) {
            for (Part old : before.parts) {
                if (old.copy != part.copy
                        || !old.piece.equals(part.piece)
                        || !old.part.name().equals(part.part.name())) {
                    continue;
                }
                part.ticks = old.ticks;
                part.ticksBefore = old.ticksBefore;
                if (part.motion.driver().kind() == old.motion.driver().kind()) {
                    part.posed = old.posed;
                    part.posedBefore = old.posedBefore;
                    part.level = old.level;
                    part.levelBefore = old.levelBefore;
                }
                break;
            }
        }
        age = before.age;
    }

    /**
     * One tick of the game.
     *
     * @param state   what the machine does
     * @param stopped whether its owner has suspended it, so that everything stands still
     */
    void tick(MultimeshCondition.State state, boolean stopped) {
        tick(state, stopped, 0, name -> 0);
    }

    /**
     * {@link #tick(MultimeshCondition.State, boolean)} with what parts follow.
     *
     * @param progress how far the work has come, 0 to 1
     * @param values   each value by its name, 0 to 1
     */
    void tick(MultimeshCondition.State state, boolean stopped, double progress, ToDoubleFunction<String> values) {
        boolean settling = age < SETTLING;
        if (settling) age++;
        for (Part part : parts) part.tick(state, stopped, settling, progress, values);
    }

    /** Puts every part where it is {@code partial} of a tick after the last but one. */
    void pose(float partial) {
        // a parent stands before its children
        for (Part part : parts) part.pose(partial);
    }

    /** @return the parts and copies, in the order of the pieces and the file */
    Part[] parts() {
        return parts;
    }

    /** @return low x, y, z and high x, y, z of everywhere a face can be, or {@code null} without one */
    double @Nullable [] box() {
        return box;
    }
}
