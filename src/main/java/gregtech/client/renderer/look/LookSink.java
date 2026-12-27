package gregtech.client.renderer.look;

import dev.orthlib.api.geometry.Bounds3;
import dev.orthlib.api.geometry.BoxFace;
import dev.orthlib.api.geometry.Point3;
import dev.orthlib.api.mesh.LightFloor;
import dev.orthlib.api.mesh.MeshDefinition;
import dev.orthlib.api.mesh.MeshMaterial;
import dev.orthlib.api.mesh.MeshPart;
import dev.orthlib.api.mesh.MeshQuad;
import dev.orthlib.api.mesh.MeshVertex;
import dev.orthlib.api.mesh.PartLayer;
import dev.orthlib.api.render.GameLayer;
import dev.orthlib.api.render.RenderKey;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.IntFunction;
import net.minecraft.util.EnumFacing;
import org.jetbrains.annotations.Nullable;

/**
 * Collects the faces of a look and gives them as OrthLib mesh parts: one part for each layer the faces are drawn in.
 * It holds no game object but the game's facing enum, so a look is described and checked without a client.
 *
 * <p>A face covers one side of the whole block, culled by that side's neighbour, unless it is the face of a box
 * ({@link #boxFace}, {@link #glowingBoxFace}). Its texture coordinates are those of
 * the unturned face as the game lays them out, U running from left to right on every side face as seen
 * from outside and V mirrored on the bottom face, and they stay with the corners when the face is turned in its
 * own plane, so a turn turns the picture. A lifted face stands {@link #LIFT} further out for each step, so that an
 * overlay drawn over a casing does not fight it.
 */
public final class LookSink {

    /** GTCEu's declared emissive layer, as {@code gregtech.client.renderer.EmissiveLayer} declares it. */
    public static final RenderKey BLOOM = new RenderKey("gregtech:bloom");

    /** The tint index of faces that take a machine's paint. */
    public static final int PAINT_TINT = 0;

    /** How far one step of lift moves a face out along its side, in blocks. */
    public static final double LIFT = 0.0005;

    private static final Bounds3 FULL = Bounds3.of(0, 0, 0, 1, 1, 1);
    private static final int OPAQUE_WHITE = 0xFFFFFFFF;

    /** How a face of a {@link #quad mesh} is drawn: taking the machine's paint, as it is, or glowing. */
    public enum Surface {
        PAINT,
        PLAIN,
        GLOW
    }

    private final EmissivePolicy emissive;
    private final Map<PartLayer, Bucket> buckets = new HashMap<>();
    private final List<PartLayer> order = new ArrayList<>();
    private int tint = -1;

    public LookSink(EmissivePolicy emissive) {
        this.emissive = emissive;
    }

    /** Sets the tint index of the faces added from now on: {@link #PAINT_TINT}, or -1 for none. */
    public LookSink tint(int tintIndex) {
        this.tint = tintIndex;
        return this;
    }

    /**
     * Adds a face in the game's {@code CUTOUT_MIPPED} layer, lit as the world is.
     *
     * @param side         the side of the block the face covers
     * @param sprite       the sprite, as a namespaced id such as {@code gregtech:blocks/casings/voltage/lv/side}
     * @param lift         how many steps of {@link #LIFT} the face stands out
     * @param quarterTurns quarter turns of the face in its own plane, right-handed about the positive axis of its side
     */
    public void face(EnumFacing side, String sprite, int lift, int quarterTurns) {
        add(PartLayer.game(GameLayer.CUTOUT_MIPPED), LightFloor.none(), side, sprite, lift, quarterTurns);
    }

    /**
     * Adds an emissive face where the {@link EmissivePolicy} puts it.
     *
     * @param litWhenPlain whether the face keeps full light where emissive textures are off, as a firebox's does
     */
    public void emissiveFace(EnumFacing side, String sprite, int lift, int quarterTurns, boolean litWhenPlain) {
        switch (emissive) {
            case DECLARED -> add(PartLayer.declared(BLOOM), LightFloor.full(), side, sprite, lift, quarterTurns);
            case FALLBACK -> add(PartLayer.game(GameLayer.CUTOUT), LightFloor.full(), side, sprite, lift, quarterTurns);
            case PLAIN ->
                add(
                        PartLayer.game(GameLayer.CUTOUT_MIPPED),
                        litWhenPlain ? LightFloor.full() : LightFloor.none(),
                        side,
                        sprite,
                        lift,
                        quarterTurns);
        }
    }

    /**
     * Adds a face of any four flat, convex corners. A painted face takes {@link #PAINT_TINT} and the others none,
     * whatever {@link #tint} is set; a glowing face goes where an emissive one goes and is not lit where emissive
     * textures are off.
     *
     * @param corners  the corners within the block, counterclockwise as seen from the front of the face
     * @param uvs      each corner's texture coordinates, from 0 to 1
     * @param sprite   the sprite, as a namespaced id
     * @param cullSide the side whose neighbour hides the face, or {@code null} for a face never hidden
     */
    public void quad(
            List<Point3> corners, double[][] uvs, String sprite, Surface surface, @Nullable EnumFacing cullSide) {
        int before = tint;
        tint = surface == Surface.PAINT ? PAINT_TINT : -1;
        PartLayer layer = PartLayer.game(GameLayer.CUTOUT_MIPPED);
        LightFloor floor = LightFloor.none();
        if (surface == Surface.GLOW && emissive != EmissivePolicy.PLAIN) {
            layer = emissive == EmissivePolicy.DECLARED ? PartLayer.declared(BLOOM) : PartLayer.game(GameLayer.CUTOUT);
            floor = LightFloor.full();
        }
        add(layer, floor, sprite, material -> quad(corners, uvs, material, cullSide));
        tint = before;
    }

    /** A face of four corners with their texture coordinates. */
    static MeshQuad quad(List<Point3> corners, double[][] uvs, int material, @Nullable EnumFacing cullSide) {
        List<MeshVertex> vertices = new ArrayList<>(4);
        for (int i = 0; i < 4; i++) {
            vertices.add(new MeshVertex(corners.get(i), (float) uvs[i][0], (float) uvs[i][1]));
        }
        return MeshQuad.of(vertices, material, Optional.ofNullable(cullSide).map(LookSink::boxFace));
    }

    /**
     * @return the parts, one for each layer with faces: the game's layers in their order, then the declared layer;
     *         within a part the faces keep the order they were added in
     */
    public List<MeshPart> parts() {
        List<PartLayer> layers = new ArrayList<>(order);
        layers.sort((a, b) -> Integer.compare(rank(a), rank(b)));
        List<MeshPart> parts = new ArrayList<>(layers.size());
        for (PartLayer layer : layers) {
            Bucket bucket = buckets.get(layer);
            parts.add(new MeshPart(MeshDefinition.of(bucket.quads, bucket.materials), layer));
        }
        return List.copyOf(parts);
    }

    private void add(PartLayer layer, LightFloor floor, EnumFacing side, String sprite, int lift, int quarterTurns) {
        add(layer, floor, sprite, material -> quad(side, material, lift, quarterTurns));
    }

    private void add(PartLayer layer, LightFloor floor, String sprite, IntFunction<MeshQuad> quad) {
        Bucket bucket = buckets.computeIfAbsent(layer, key -> {
            order.add(key);
            return new Bucket();
        });
        MeshMaterial material = new MeshMaterial(sprite, OPAQUE_WHITE, tint, true, floor);
        int index = bucket.indices.computeIfAbsent(material, key -> {
            bucket.materials.add(key);
            return bucket.materials.size() - 1;
        });
        bucket.quads.add(quad.apply(index));
    }

    /**
     * Adds a face of a box within the block in the game's {@code CUTOUT_MIPPED} layer, lit as the world is. It is
     * culled by its side where it lies on that side of the block, and drawn always where it lies within, as the
     * drawing culls the face of a box.
     *
     * @param side   the side of the box the face covers
     * @param bounds the box, within the block
     * @param sprite the sprite, as a namespaced id
     */
    public void boxFace(EnumFacing side, Bounds3 bounds, String sprite) {
        add(
                PartLayer.game(GameLayer.CUTOUT_MIPPED),
                LightFloor.none(),
                sprite,
                material -> boxQuad(side, bounds, material, 0, 0, 0, flush(side, bounds), true));
    }

    /**
     * Adds a face of a box within the block in a layer, culled by its side where it lies on that side of the block.
     * Its texture lies as a block face of CodeChickenLib's lies, as the pipe drawing drew it: on a bottom face too,
     * which {@link #boxFace(EnumFacing, Bounds3, String)} turns over as the cube renderers drew it.
     *
     * @param layer  the layer the face is drawn in
     * @param floor  the least light it is drawn with
     * @param side   the side of the box the face covers
     * @param bounds the box, within the block
     * @param sprite the sprite, as a namespaced id
     */
    public void boxFace(PartLayer layer, LightFloor floor, EnumFacing side, Bounds3 bounds, String sprite) {
        add(layer, floor, sprite, material -> boxQuad(side, bounds, material, 0, 0, 0, flush(side, bounds), false));
    }

    /**
     * Adds a glowing face of a box moved by an offset, which may take it outside the block, and never culled: lit
     * fully, in the declared emissive layer under {@link EmissivePolicy#DECLARED} and with the {@code CUTOUT} faces
     * otherwise, whatever the emissive setting, as a face drawn as emissive by hand is.
     */
    public void glowingBoxFace(EnumFacing side, Bounds3 bounds, String sprite, double dx, double dy, double dz) {
        PartLayer layer =
                emissive == EmissivePolicy.DECLARED ? PartLayer.declared(BLOOM) : PartLayer.game(GameLayer.CUTOUT);
        add(layer, LightFloor.full(), sprite, material -> boxQuad(side, bounds, material, dx, dy, dz, false, true));
    }

    /** Whether a box's face lies on that side of the block. */
    static boolean flush(EnumFacing side, Bounds3 bounds) {
        return switch (side) {
            case DOWN -> bounds.minimum().y() <= 0;
            case UP -> bounds.maximum().y() >= 1;
            case NORTH -> bounds.minimum().z() <= 0;
            case SOUTH -> bounds.maximum().z() >= 1;
            case WEST -> bounds.minimum().x() <= 0;
            case EAST -> bounds.maximum().x() >= 1;
        };
    }

    /** A face of a box, moved, culled by its side or by none, its texture turned over on a bottom face or not. */
    static MeshQuad boxQuad(
            EnumFacing side,
            Bounds3 bounds,
            int material,
            double dx,
            double dy,
            double dz,
            boolean culled,
            boolean turnBottom) {
        BoxFace face = boxFace(side);
        MeshQuad flat = MeshQuad.cuboidFace(bounds, face, material, turnBottom && side == EnumFacing.DOWN);
        List<MeshVertex> vertices = new ArrayList<>(4);
        for (MeshVertex vertex : flat.vertices()) {
            Point3 at = vertex.position();
            vertices.add(new MeshVertex(new Point3(at.x() + dx, at.y() + dy, at.z() + dz), vertex.u(), vertex.v()));
        }
        return MeshQuad.of(vertices, material, culled ? Optional.of(face) : Optional.empty());
    }

    /** A face of the whole block on one side, turned in its plane and lifted out, culled by that side. */
    static MeshQuad quad(EnumFacing side, int material, int lift, int quarterTurns) {
        BoxFace face = boxFace(side);
        MeshQuad flat = MeshQuad.cuboidFace(FULL, face, material, side == EnumFacing.DOWN);
        int turns = Math.floorMod(quarterTurns, 4);
        double out = lift * LIFT;
        List<MeshVertex> vertices = new ArrayList<>(4);
        for (MeshVertex vertex : flat.vertices()) {
            Point3 turned = turn(vertex.position(), side.getAxis(), turns);
            Point3 moved = new Point3(
                    turned.x() + out * side.getXOffset(),
                    turned.y() + out * side.getYOffset(),
                    turned.z() + out * side.getZOffset());
            vertices.add(new MeshVertex(moved, vertex.u(), vertex.v()));
        }
        return MeshQuad.of(vertices, material, Optional.of(face));
    }

    /** Turns a point about the block's centre line on an axis, by right-handed quarter turns, exactly. */
    static Point3 turn(Point3 point, EnumFacing.Axis axis, int quarterTurns) {
        double x = point.x() - 0.5, y = point.y() - 0.5, z = point.z() - 0.5;
        for (int i = 0; i < quarterTurns; i++) {
            double a, b;
            switch (axis) {
                case X -> {
                    a = -z;
                    b = y;
                    y = a;
                    z = b;
                }
                case Y -> {
                    a = z;
                    b = -x;
                    x = a;
                    z = b;
                }
                case Z -> {
                    a = -y;
                    b = x;
                    x = a;
                    y = b;
                }
            }
        }
        return new Point3(x + 0.5, y + 0.5, z + 0.5);
    }

    static BoxFace boxFace(EnumFacing side) {
        return switch (side) {
            case DOWN -> BoxFace.MIN_Y;
            case UP -> BoxFace.MAX_Y;
            case NORTH -> BoxFace.MIN_Z;
            case SOUTH -> BoxFace.MAX_Z;
            case WEST -> BoxFace.MIN_X;
            case EAST -> BoxFace.MAX_X;
        };
    }

    private static int rank(PartLayer layer) {
        return switch (layer) {
            case PartLayer.Game game -> game.layer().ordinal();
            case PartLayer.Declared declared -> GameLayer.values().length;
        };
    }

    private static final class Bucket {

        final List<MeshQuad> quads = new ArrayList<>();
        final List<MeshMaterial> materials = new ArrayList<>();
        final Map<MeshMaterial, Integer> indices = new HashMap<>();
    }
}
