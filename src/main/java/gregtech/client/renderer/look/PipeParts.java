package gregtech.client.renderer.look;

import dev.orthlib.api.geometry.Bounds3;
import dev.orthlib.api.mesh.LightFloor;
import dev.orthlib.api.mesh.MeshPart;
import dev.orthlib.api.mesh.PartLayer;
import dev.orthlib.api.render.GameLayer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.util.EnumFacing;
import org.jetbrains.annotations.Nullable;

/**
 * The parts a kind of pipe can draw, one entry for each face code of {@link PipeFaces}: every face of every box the
 * pipe drawing draws, with its layers, each restrictor and the blocked overlay. Pipes are drawn in the game's
 * {@code CUTOUT} layer, lit as the world is; the emissive overlay in the declared emissive layer where it is declared,
 * and with the {@code CUTOUT} faces where it is not.
 */
public final class PipeParts {

    /** The restrictor sprite for each mask of blocked borders (top 1, bottom 2, left 4, right 8), by mask. */
    static final String[] RESTRICTORS = {
        null,
        "gregtech:blocks/pipe/blocked/pipe_blocked_up",
        "gregtech:blocks/pipe/blocked/pipe_blocked_down",
        "gregtech:blocks/pipe/blocked/pipe_blocked_ud",
        "gregtech:blocks/pipe/blocked/pipe_blocked_left",
        "gregtech:blocks/pipe/blocked/pipe_blocked_ul",
        "gregtech:blocks/pipe/blocked/pipe_blocked_dl",
        "gregtech:blocks/pipe/blocked/pipe_blocked_nr",
        "gregtech:blocks/pipe/blocked/pipe_blocked_right",
        "gregtech:blocks/pipe/blocked/pipe_blocked_ur",
        "gregtech:blocks/pipe/blocked/pipe_blocked_dr",
        "gregtech:blocks/pipe/blocked/pipe_blocked_nl",
        "gregtech:blocks/pipe/blocked/pipe_blocked_lr",
        "gregtech:blocks/pipe/blocked/pipe_blocked_nd",
        "gregtech:blocks/pipe/blocked/pipe_blocked_nu",
        "gregtech:blocks/pipe/blocked/pipe_blocked",
    };

    /** The overlay over the sides of a blocked arm. */
    static final String BLOCKED = "gregtech:blocks/pipe/blocked/pipe_blocked";

    private static final PartLayer CUTOUT = PartLayer.game(GameLayer.CUTOUT);

    private PipeParts() {}

    /**
     * Describes every part a kind of pipe can draw.
     *
     * @param look             the kind of pipe
     * @param emissiveDeclared whether the emissive layer is declared, so that emissive faces go to it
     * @return the parts of each face code, by code
     */
    public static Map<Integer, List<MeshPart>> parts(PipeLook look, boolean emissiveDeclared) {
        Map<Integer, List<MeshPart>> parts = new TreeMap<>();
        for (EnumFacing face : EnumFacing.VALUES) {
            sides(parts, look, PipeFaces.CORE, face, emissiveDeclared);
            layers(
                    parts,
                    PipeFaces.code(PipeFaces.OPEN, PipeFaces.CORE, face, 0),
                    look.open(),
                    face,
                    PipeFaces.CORE,
                    look);
            List<PipeLook.Layer> isolated = look.isolated() == null ? look.open() : look.isolated();
            layers(
                    parts,
                    PipeFaces.code(PipeFaces.ISOLATED, PipeFaces.CORE, face, 0),
                    isolated,
                    face,
                    PipeFaces.CORE,
                    look);
        }
        for (EnumFacing arm : EnumFacing.VALUES) {
            int box = PipeFaces.arm(arm);
            for (EnumFacing face : EnumFacing.VALUES) {
                if (face.getAxis() == arm.getAxis()) continue;
                sides(parts, look, box, face, emissiveDeclared);
                single(parts, PipeFaces.code(PipeFaces.BLOCKED, box, face, 0), BLOCKED, CUTOUT, face, box, look);
            }
            sides(parts, look, box, arm, false);
            layers(parts, PipeFaces.code(PipeFaces.OPEN, box, arm, 0), look.open(), arm, box, look);
            int cover = PipeFaces.coverArm(arm);
            layers(parts, PipeFaces.code(PipeFaces.OPEN, cover, arm, 0), look.open(), arm, cover, look);
        }
        return parts;
    }

    /** The box a frame's faces are drawn on: within the block by a thousandth, so that covers draw over it. */
    private static final Bounds3 FRAME = Bounds3.of(0.001, 0.001, 0.001, 0.999, 0.999, 0.999);

    /**
     * Describes the faces of a frame a pipe stands in, in the frame material's colour.
     *
     * @param sprite the frame's sprite, by its material's icon set
     * @return the parts of the face on each side, by side index
     */
    public static List<List<MeshPart>> frame(String sprite) {
        List<List<MeshPart>> faces = new ArrayList<>(6);
        for (EnumFacing side : EnumFacing.VALUES) {
            LookSink sink = new LookSink(EmissivePolicy.PLAIN);
            sink.tint(PipeLook.FRAME).boxFace(CUTOUT, LightFloor.none(), side, FRAME, sprite);
            faces.add(sink.parts());
        }
        return List.copyOf(faces);
    }

    /** A side face, its restrictors and, where the pipe has one, its emissive overlay. */
    private static void sides(
            Map<Integer, List<MeshPart>> parts, PipeLook look, int box, EnumFacing face, boolean emissiveDeclared) {
        layers(parts, PipeFaces.code(PipeFaces.SIDE, box, face, 0), look.side(), face, box, look);
        for (int mask = 1; mask < 16; mask++) {
            single(
                    parts,
                    PipeFaces.code(PipeFaces.RESTRICT, box, face, mask),
                    RESTRICTORS[mask],
                    CUTOUT,
                    face,
                    box,
                    look);
        }
        if (look.emissive() != null && face.getAxis() != armAxis(box)) {
            PartLayer layer = emissiveDeclared ? PartLayer.declared(LookSink.BLOOM) : CUTOUT;
            single(parts, PipeFaces.code(PipeFaces.EMISSIVE, box, face, 0), look.emissive(), layer, face, box, look);
        }
    }

    private static EnumFacing.Axis armAxis(int box) {
        return box == PipeFaces.CORE ? null : EnumFacing.VALUES[(box - 1) % 6].getAxis();
    }

    private static void layers(
            Map<Integer, List<MeshPart>> parts,
            int code,
            List<PipeLook.Layer> layers,
            EnumFacing face,
            int box,
            PipeLook look) {
        Bounds3 bounds = faceBounds(box, face, look.thickness());
        if (layers.isEmpty() || bounds == null) return;
        LookSink sink = new LookSink(EmissivePolicy.PLAIN);
        for (PipeLook.Layer layer : layers) {
            sink.tint(layer.tint()).boxFace(CUTOUT, LightFloor.none(), face, bounds, layer.sprite());
        }
        parts.put(code, sink.parts());
    }

    private static void single(
            Map<Integer, List<MeshPart>> parts,
            int code,
            String sprite,
            PartLayer layer,
            EnumFacing face,
            int box,
            PipeLook look) {
        Bounds3 bounds = faceBounds(box, face, look.thickness());
        if (bounds == null) return;
        LookSink sink = new LookSink(EmissivePolicy.PLAIN);
        sink.tint(-1).boxFace(layer, LightFloor.none(), face, bounds, sprite);
        parts.put(code, sink.parts());
    }

    /**
     * A box whose face on a side has the corners the drawing gives that face of the box a code names, or {@code null}
     * where that face has no area. A full-width pipe's arm has no length, so its four sides have no area and are left
     * out; its end, and the end of any arm standing off a cover, lies where the drawing puts it, though the box
     * between that end and the other has no depth or is turned inside out: the face keeps its plane and is given a box
     * reaching from it to the far side of the block, which does not move its corners or its texture.
     */
    static @Nullable Bounds3 faceBounds(int box, EnumFacing face, float thickness) {
        double[] min = new double[3], max = new double[3];
        corners(box, thickness, min, max);
        int axis = face.getAxis().ordinal();
        for (int other = 0; other < 3; other++) {
            if (other != axis && max[other] <= min[other]) return null;
        }
        if (max[axis] <= min[axis]) {
            if (face.getAxisDirection() == EnumFacing.AxisDirection.NEGATIVE) {
                max[axis] = 1;
            } else {
                min[axis] = 0;
            }
        }
        return Bounds3.of(min[0], min[1], min[2], max[0], max[1], max[2]);
    }

    /** The least and greatest corners of the box a code names, as the drawing gives them, by axis x, y, z. */
    private static void corners(int box, float thickness, double[] min, double[] max) {
        float low = (1.0f - thickness) / 2.0f, high = low + thickness;
        for (int axis = 0; axis < 3; axis++) {
            min[axis] = low;
            max[axis] = high;
        }
        if (box == PipeFaces.CORE) return;
        boolean cover = box >= 7;
        EnumFacing side = EnumFacing.VALUES[(box - 1) % 6];
        int axis = side.getAxis().ordinal();
        if (side.getAxisDirection() == EnumFacing.AxisDirection.NEGATIVE) {
            min[axis] = cover ? 0.001 : 0f;
            max[axis] = low;
        } else {
            min[axis] = high;
            max[axis] = cover ? 0.999 : 1f;
        }
    }
}
