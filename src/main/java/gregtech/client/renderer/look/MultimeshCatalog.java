package gregtech.client.renderer.look;

import dev.orthlib.api.geometry.Point3;
import dev.orthlib.api.mesh.LightFloor;
import dev.orthlib.api.mesh.MeshDefinition;
import dev.orthlib.api.mesh.MeshMaterial;
import dev.orthlib.api.mesh.MeshPart;
import dev.orthlib.api.mesh.MeshQuad;
import dev.orthlib.api.mesh.MeshVertex;
import dev.orthlib.api.mesh.PartLayer;
import dev.orthlib.api.render.DeclaredLayer;
import dev.orthlib.api.render.GameLayer;
import dev.orthlib.api.render.RenderKey;
import dev.orthlib.client.mesh.PartCatalog;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.renderer.vertex.VertexFormat;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.Nullable;

/**
 * The finished quads of one multimesh model: every face baked once, unturned, for the atlas of one bake, and turned on
 * first use. Nothing in it changes but the turned quads it keeps, so any thread may ask it, and it stays good after a
 * later bake replaced it. A {@link Part} belongs to the catalog that made it: take both from one read of
 * {@link Multimeshes#catalog}, as a later read may give another catalog, which refuses the parts of this one.
 *
 * <p>Body faces count from the low corner of their group's cell, faces of moving parts from that of the controller's.
 * A turn is about the middle of that block; the cell itself is turned with {@link MultimeshTurn#vector}.
 */
@SideOnly(Side.CLIENT)
final class MultimeshCatalog {

    /** The sprite id of faces whose real sprite is chosen later: they are baked with the atlas's missing sprite. */
    private static final String STAND_IN = "gregtech:multimesh_stand_in";

    private static final float UNIT = 1024;
    private static final MultimeshTurn UNTURNED = new MultimeshTurn(EnumFacing.EAST, EnumFacing.UP, EnumFacing.SOUTH);

    private final MultimeshFile model;
    /** What the parts made by this catalog carry. */
    private final Object identity;

    private final Map<String, Piece> pieces;
    private final List<List<BakedQuad>> quads;
    /**
     * For each part with casing or fluid faces, each quad's four places on the sprite, or {@code null} for a quad that
     * shows what the casing shows there; {@code null} for every other part.
     */
    private final List<float @Nullable [][]> casingPlaces;

    private final ConcurrentHashMap<Key, List<BakedQuad>> turned = new ConcurrentHashMap<>();

    private MultimeshCatalog(
            MultimeshFile model,
            Object identity,
            Map<String, Piece> pieces,
            List<List<BakedQuad>> quads,
            List<float @Nullable [][]> casingPlaces) {
        this.model = model;
        this.identity = identity;
        this.pieces = pieces;
        this.quads = quads;
        this.casingPlaces = casingPlaces;
    }

    /**
     * Bakes a model for an atlas. Client thread, with the atlas stitched.
     *
     * @param sprites the atlas's sprite for a sprite id
     * @param standIn the sprite that casing and fluid faces are baked with
     * @param layers  the declared layers, holding {@link LookSink#BLOOM} where {@code policy} is
     *                {@link EmissivePolicy#DECLARED}
     */
    static MultimeshCatalog bake(
            MultimeshFile model,
            EmissivePolicy policy,
            Function<String, TextureAtlasSprite> sprites,
            TextureAtlasSprite standIn,
            Object atlas,
            Map<RenderKey, ? extends DeclaredLayer<?>> layers,
            Runnable threadCheck) {
        Baking baking = new Baking(model, policy);
        Map<String, Piece> pieces = new LinkedHashMap<>();
        model.pieces().forEach((name, piece) -> pieces.put(name, baking.piece(piece)));

        List<List<BakedQuad>> quads = new ArrayList<>(baking.parts.size());
        // a model of nothing but handed-over faces has no part to bake
        if (!baking.parts.isEmpty()) {
            Map<String, TextureAtlasSprite> bySprite = new HashMap<>();
            for (MeshPart part : baking.parts) {
                part.mesh()
                        .materials()
                        .forEach(material -> bySprite.computeIfAbsent(
                                material.spriteId(), id -> id.equals(STAND_IN) ? standIn : sprites.apply(id)));
            }
            PartCatalog catalog = PartCatalog.bake(baking.parts, atlas, bySprite, layers, threadCheck);
            for (int part = 0; part < catalog.partCount(); part++) {
                quads.add(List.copyOf(catalog.quads(part)));
            }
            // the quads are ours to keep; the catalog is of no further use
            catalog.close();
        }
        return new MultimeshCatalog(
                model, baking.identity, Collections.unmodifiableMap(pieces), quads, baking.casingPlaces);
    }

    /** @return the model the quads were baked from */
    MultimeshFile model() {
        return model;
    }

    /** @return the baked groups of a piece of the model */
    Piece piece(String name) {
        Piece piece = pieces.get(name);
        if (piece == null) throw new IllegalArgumentException("no piece " + name);
        return piece;
    }

    /**
     * The quads of a part that are drawn in one layer, for a machine that stands the way of {@code turn}. Each list is
     * made once and cannot be changed. A part without {@linkplain Part#casing casing faces} has all its quads in
     * {@link Part#layer} and none elsewhere. A part with casing faces has, for each face in turn, a quad for each look
     * that the casing shows in {@code layer} on the side the turned face points to, in the order of the looks.
     * A block's own casing face on a side of its cell is instead drawn as that part of the casing: with the places on
     * the sprites that the casing's own quads have there, and only where they lie.
     *
     * <p>A look is answered for exactly its {@link Look#layer}, with light or without: no setting is read here.
     *
     * @param part   a part of this catalog
     * @param casing what the casing shows, needed where the part has casing faces and ignored where it has none
     * @throws IllegalArgumentException if the part is another catalog's, or a needed casing is missing
     */
    List<BakedQuad> quads(Part part, MultimeshTurn turn, @Nullable Casing casing, PartLayer layer) {
        if (part.catalog() != identity) {
            throw new IllegalArgumentException(
                    "a part of another catalog: take the catalog and its parts from one read of Multimeshes.catalog");
        }
        int number = part.number();
        if (!part.casing()) {
            if (!layer.equals(part.layer())) return List.of();
            if (turn.equals(UNTURNED)) return quads.get(number);
            casing = null;
        } else if (casing == null) {
            throw new IllegalArgumentException("a part with casing faces needs the casing's looks");
        }
        // only casing faces are asked for by layer, so the other parts keep one list for each turn
        return cached(new Key(number, turn, casing, casing == null ? null : layer));
    }

    /**
     * The quads of a part with a tank's faces, each showing the looks of a fluid in place of the missing sprite it was
     * baked with, as a casing face shows the casing's.
     *
     * @param fluid what the fluid shows on each side
     * @throws IllegalArgumentException if the part is another catalog's or has no tank
     */
    List<BakedQuad> fluidQuads(Part part, MultimeshTurn turn, Casing fluid, PartLayer layer) {
        if (part.catalog() != identity || part.tank() == null) {
            throw new IllegalArgumentException("not a part of this catalog with a tank's faces");
        }
        return cached(new Key(part.number(), turn, fluid, layer));
    }

    private List<BakedQuad> cached(Key key) {
        List<BakedQuad> known = turned.get(key);
        if (known != null) return known;
        return turned.computeIfAbsent(key, this::make);
    }

    private List<BakedQuad> make(Key key) {
        List<BakedQuad> base = quads.get(key.part());
        float[][] places = casingPlaces.get(key.part());
        Casing casing = key.casing();
        boolean mirrors = key.turn().mirrors();
        List<BakedQuad> out = new ArrayList<>(base.size());
        for (int i = 0; i < base.size(); i++) {
            BakedQuad quad = base.get(i);
            EnumFacing face = turn(key.turn(), quad.getFace());
            int[] data = turn(quad, key.turn(), mirrors);
            if (casing == null) {
                out.add(new BakedQuad(
                        data,
                        quad.getTintIndex(),
                        face,
                        quad.getSprite(),
                        quad.shouldApplyDiffuseLighting(),
                        quad.getFormat()));
                continue;
            }
            if (places[i] == null) {
                for (Shown shown : casing.shown(face)) {
                    if (shown.look().layer().equals(key.layer())) cut(out, data, quad, face, shown);
                }
                continue;
            }
            for (Look look : casing.on(face)) {
                if (!look.layer().equals(key.layer())) continue;
                float[] atlas = new float[8];
                for (int v = 0; v < 4; v++) {
                    int source = source(v, mirrors);
                    atlas[v * 2] = look.sprite().getInterpolatedU(places[i][source * 2] * 16);
                    atlas[v * 2 + 1] = look.sprite().getInterpolatedV(places[i][source * 2 + 1] * 16);
                }
                out.add(dress(data, quad, face, look, atlas));
            }
        }
        return List.copyOf(out);
    }

    /** @return the vertex data of a quad, turned */
    private static int[] turn(BakedQuad quad, MultimeshTurn turn, boolean mirrors) {
        VertexFormat format = quad.getFormat();
        int stride = format.getIntegerSize();
        int normal = format.hasNormal() ? format.getNormalOffset() / 4 : -1;
        int[] from = quad.getVertexData();
        int[] data = new int[from.length];
        for (int v = 0; v < 4; v++) {
            int at = v * stride;
            System.arraycopy(from, source(v, mirrors) * stride, data, at, stride);
            float x = Float.intBitsToFloat(data[at]) - 0.5F;
            float y = Float.intBitsToFloat(data[at + 1]) - 0.5F;
            float z = Float.intBitsToFloat(data[at + 2]) - 0.5F;
            data[at] = Float.floatToRawIntBits(x * turn.x().getXOffset()
                    + y * turn.y().getXOffset()
                    + z * turn.z().getXOffset()
                    + 0.5F);
            data[at + 1] = Float.floatToRawIntBits(x * turn.x().getYOffset()
                    + y * turn.y().getYOffset()
                    + z * turn.z().getYOffset()
                    + 0.5F);
            data[at + 2] = Float.floatToRawIntBits(x * turn.x().getZOffset()
                    + y * turn.y().getZOffset()
                    + z * turn.z().getZOffset()
                    + 0.5F);
            if (normal >= 0) data[at + normal] = turnNormal(turn, data[at + normal]);
        }
        return data;
    }

    /** @return which corner of the unturned quad a corner comes from: a mirror turns 1, 4, 3, 2 back outwards */
    private static int source(int corner, boolean mirrors) {
        return mirrors && corner != 0 ? 4 - corner : corner;
    }

    /** Adds the parts of a face on a side of its cell that one quad of the casing shows. */
    private static void cut(List<BakedQuad> out, int[] turned, BakedQuad quad, EnumFacing face, Shown shown) {
        int stride = quad.getFormat().getIntegerSize();
        int first = MultimeshSpot.first(face), second = MultimeshSpot.second(face);
        List<double[]> corners = new ArrayList<>(4);
        for (int v = 0; v < 4; v++) {
            corners.add(new double[] {
                Float.intBitsToFloat(turned[v * stride + first]), Float.intBitsToFloat(turned[v * stride + second])
            });
        }
        for (MultimeshSpot spot : shown.spots()) {
            List<double[]> left = spot.cut(corners);
            int last = left.size() - 1;
            // a fan of quads, the last of them a triangle where the corners are odd in number
            for (int i = 1; i < last; i += 2) {
                int[] from = {0, i, i + 1, Math.min(i + 2, last)};
                int[] data = turned.clone();
                float[] atlas = new float[8];
                for (int v = 0; v < 4; v++) {
                    double[] at = left.get(from[v]);
                    double[] place = spot.place(at[0], at[1]);
                    data[v * stride + first] = Float.floatToRawIntBits((float) at[0]);
                    data[v * stride + second] = Float.floatToRawIntBits((float) at[1]);
                    atlas[v * 2] = (float) place[0];
                    atlas[v * 2 + 1] = (float) place[1];
                }
                out.add(dress(data, quad, face, shown.look(), atlas));
            }
        }
    }

    /**
     * A casing face with one look. A look with light takes the game's block format, whose words 4 and 5 are the place
     * on the sprite as in the format the face was baked in, and word 6 the light in place of the normal.
     *
     * @param turned the face's turned vertex data, baked without light
     * @param atlas  the four places in the atlas, u and v in turn
     */
    private static BakedQuad dress(int[] turned, BakedQuad quad, EnumFacing face, Look look, float[] atlas) {
        VertexFormat format = look.light() > 0 ? DefaultVertexFormats.BLOCK : quad.getFormat();
        int stride = format.getIntegerSize();
        int uv = format.getUvOffsetById(0) / 4;
        int[] data = turned.clone();
        for (int v = 0; v < 4; v++) {
            int at = v * stride;
            data[at + uv] = Float.floatToRawIntBits(atlas[v * 2]);
            data[at + uv + 1] = Float.floatToRawIntBits(atlas[v * 2 + 1]);
            if (look.light() > 0) {
                data[at + format.getUvOffsetById(1) / 4] = look.light() << 4 | look.light() << 4 << 16;
            }
        }
        return new BakedQuad(data, look.tintIndex(), face, look.sprite(), look.diffuse(), format);
    }

    private static EnumFacing turn(MultimeshTurn turn, EnumFacing side) {
        BlockPos to = turn.vector(new BlockPos(side.getDirectionVec()));
        return EnumFacing.getFacingFromVector(to.getX(), to.getY(), to.getZ());
    }

    // A normal packed as three signed bytes and a padding byte, low byte first.
    private static int turnNormal(MultimeshTurn turn, int packed) {
        int x = (byte) packed, y = (byte) (packed >> 8), z = (byte) (packed >> 16);
        int nx = x * turn.x().getXOffset()
                + y * turn.y().getXOffset()
                + z * turn.z().getXOffset();
        int ny = x * turn.x().getYOffset()
                + y * turn.y().getYOffset()
                + z * turn.z().getYOffset();
        int nz = x * turn.x().getZOffset()
                + y * turn.y().getZOffset()
                + z * turn.z().getZOffset();
        return (packed & 0xFF000000) | (nz & 0xFF) << 16 | (ny & 0xFF) << 8 | (nx & 0xFF);
    }

    /**
     * One thing a casing shows on a side.
     *
     * @param layer     the layer its quads are answered for
     * @param tintIndex the tint index of its quads, or -1 for none
     * @param light     the light it has at least, 0 to 15; it changes the quad's light and not its layer
     * @param diffuse   whether it is shaded by the way its face points
     */
    record Look(TextureAtlasSprite sprite, PartLayer layer, int tintIndex, int light, boolean diffuse) {

        Look {
            Objects.requireNonNull(sprite, "sprite");
            Objects.requireNonNull(layer, "layer");
            if (tintIndex < -1) throw new IllegalArgumentException("no tint index " + tintIndex);
            if (light < 0 || light > LightFloor.MAX_LEVEL) throw new IllegalArgumentException("no light " + light);
        }
    }

    /**
     * A quad of a casing.
     *
     * @param spots where it lies on its side and what it shows there
     */
    record Shown(Look look, List<MultimeshSpot> spots) {

        Shown {
            Objects.requireNonNull(look, "look");
            spots = List.copyOf(spots);
        }
    }

    /**
     * What a casing block shows on each of its six sides: the quads of the block as it stands alone, plain and not
     * connected to its neighbours, from the lowest to the topmost. A side may show nothing, and then a face that points
     * there is not drawn.
     *
     * <p>The catalog reads no setting for a casing: the caller resolves the block's own, such as whether it blooms, into
     * each look's layer and light, and makes new casings when a setting changes.
     *
     * <p>Casings with equal quads are equal and share what a catalog keeps for them. The hash is made once, so a caller
     * can keep one casing for each block state and ask with it every time.
     */
    static final class Casing {

        private final List<List<Shown>> bySide;
        private final List<List<Look>> looks;
        private final int hash;

        private Casing(List<List<Shown>> bySide) {
            this.bySide = bySide;
            this.looks = bySide.stream()
                    .map(side -> side.stream().map(Shown::look).distinct().toList())
                    .toList();
            this.hash = bySide.hashCode();
        }

        /** @param quads what the block draws on a side, from the lowest to the topmost */
        static Casing of(Function<EnumFacing, List<Shown>> quads) {
            List<List<Shown>> bySide = new ArrayList<>(EnumFacing.VALUES.length);
            for (EnumFacing side : EnumFacing.VALUES) bySide.add(List.copyOf(quads.apply(side)));
            return new Casing(List.copyOf(bySide));
        }

        /** @return the quads of a side, in order */
        List<Shown> shown(EnumFacing side) {
            return bySide.get(side.getIndex());
        }

        /** @return the different looks of a side, in order */
        List<Look> on(EnumFacing side) {
            return looks.get(side.getIndex());
        }

        @Override
        public boolean equals(Object other) {
            return this == other
                    || other instanceof Casing casing && hash == casing.hash && bySide.equals(casing.bySide);
        }

        @Override
        public int hashCode() {
            return hash;
        }
    }

    /**
     * What a piece draws.
     *
     * @param slices the groups each cell draws itself, by the cell before any shift; a cell with nothing but handed-over
     *               faces has none
     * @param states the state groups, which the controller draws
     * @param moving the moving parts, in the file's order
     */
    record Piece(Map<BlockPos, List<Group>> slices, List<Group> states, List<Moving> moving) {}

    /** A moving part and what it draws. */
    record Moving(MultimeshPart part, List<Group> groups) {}

    /**
     * A group of faces that are drawn or not together.
     *
     * @param cell the group's cell before any shift, or {@code null} in a moving part
     */
    record Group(@Nullable BlockPos cell, @Nullable MultimeshCondition when, List<Part> parts) {}

    /**
     * The faces of a group that draw in one layer and take their sprite from one place.
     *
     * @param catalog the identity of the catalog the part belongs to
     * @param number  its place among that catalog's parts
     * @param layer   the layer its faces draw in; casing faces draw in the layers of the casing's looks instead
     * @param casing  whether the sprite is the casing's, given with each request
     * @param tank   the tank whose fluid these faces show, or {@code null}; they are baked with the missing sprite, and
     *               {@link #fluidQuads} gives them a fluid's
     * @param lights in a state group, the cell each quad takes its light from, counted from the group's before the turn;
     *               else empty
     */
    record Part(
            Object catalog,
            int number,
            PartLayer layer,
            boolean casing,
            @Nullable String tank,
            List<BlockPos> lights) {}

    private record Key(
            int part,
            MultimeshTurn turn,
            @Nullable Casing casing,
            @Nullable PartLayer layer) {}

    /** What the faces of one part share: in a state group also the cell they take their light from. */
    private record Kind(
            PartLayer layer,
            boolean casing,
            @Nullable String tank,
            @Nullable BlockPos light) {}

    /** The faces of one part as they are collected. */
    private static final class Faces {

        private final List<MeshQuad> quads = new ArrayList<>();
        private final List<MeshMaterial> materials = new ArrayList<>();
        private final List<float @Nullable []> places = new ArrayList<>();
        private final List<BlockPos> lights = new ArrayList<>();
    }

    /** One bake's collecting of a model's faces into parts. */
    private static final class Baking {

        private final MultimeshFile model;
        private final EmissivePolicy policy;
        private final Object identity = new Object();
        private final List<MeshPart> parts = new ArrayList<>();
        private final List<float @Nullable [][]> casingPlaces = new ArrayList<>();

        private Baking(MultimeshFile model, EmissivePolicy policy) {
            this.model = model;
            this.policy = policy;
        }

        Piece piece(MultimeshPiece piece) {
            Map<BlockPos, List<Group>> slices = new LinkedHashMap<>();
            List<Group> states = new ArrayList<>();
            for (MultimeshGroup group : piece.body()) {
                if (group.stateGroup()) {
                    boolean open = piece.cells()
                            .getOrDefault(MultimeshPiece.CellKind.OPEN, List.of())
                            .contains(group.cell());
                    add(states, group.lit(open), true, false);
                } else {
                    add(slices.computeIfAbsent(group.cell(), cell -> new ArrayList<>()), group, false, true);
                }
            }
            slices.values().removeIf(List::isEmpty);
            slices.replaceAll((cell, groups) -> List.copyOf(groups));
            List<Moving> moving = new ArrayList<>(piece.moving().size());
            for (MultimeshPart part : piece.moving()) {
                List<Group> groups = new ArrayList<>(part.groups().size());
                for (MultimeshGroup group : part.groups()) add(groups, group, false, false);
                moving.add(new Moving(part, List.copyOf(groups)));
            }
            return new Piece(Collections.unmodifiableMap(slices), List.copyOf(states), List.copyOf(moving));
        }

        /**
         * Adds a group's parts to {@code into}, if it has a face to draw.
         *
         * @param lit   whether to keep each face's light cell
         * @param slice whether the block that stands there draws the group: a whole side of the casing is left to its
         *              model, and a part of one shows what that model shows there, whatever places the file gives
         */
        private void add(List<Group> into, MultimeshGroup group, boolean lit, boolean slice) {
            Map<Kind, Faces> byKind = new LinkedHashMap<>();
            group.faces().forEach((name, faces) -> {
                MultimeshMaterial material = model.materials().get(name);
                boolean glows = material.role() == LookSink.Surface.GLOW && policy != EmissivePolicy.PLAIN;
                PartLayer layer = layer(material, glows);
                String sprite = material.casing() || material.fluid() ? STAND_IN : material.sprite();
                int argb = 0xFF000000 | (material.tint() == null ? 0xFFFFFF : material.tint());
                MeshMaterial drawn = new MeshMaterial(
                        sprite,
                        argb,
                        material.role() == LookSink.Surface.PAINT ? LookSink.PAINT_TINT : -1,
                        true,
                        glows ? LightFloor.full() : LightFloor.none());
                for (MultimeshFace face : faces) {
                    if (slice && material.casing() && face.side() != null) continue;
                    Kind kind = new Kind(layer, material.casing(), material.tank(), lit ? face.light() : null);
                    Faces to = byKind.computeIfAbsent(kind, key -> new Faces());
                    add(to, face, drawn, material.casing() || material.fluid(), slice && face.border() != null);
                    if (lit) to.lights.add(face.light());
                }
            });
            if (byKind.isEmpty()) return;
            List<Part> made = new ArrayList<>(byKind.size());
            byKind.forEach((kind, faces) -> {
                made.add(new Part(
                        identity, parts.size(), kind.layer(), kind.casing(), kind.tank(), List.copyOf(faces.lights)));
                parts.add(new MeshPart(MeshDefinition.of(faces.quads, faces.materials), kind.layer()));
                casingPlaces.add(kind.casing() || kind.tank() != null ? faces.places.toArray(float[][]::new) : null);
            });
            into.add(new Group(group.cell(), group.when(), List.copyOf(made)));
        }

        private static void add(Faces to, MultimeshFace face, MeshMaterial material, boolean placed, boolean asCasing) {
            int index = to.materials.indexOf(material);
            if (index < 0) {
                index = to.materials.size();
                to.materials.add(material);
            }
            List<MeshVertex> vertices = new ArrayList<>(4);
            float[] places = placed ? new float[8] : null;
            for (int i = 0; i < 4; i++) {
                MultimeshFace.Corner corner = face.corners().get(i);
                vertices.add(new MeshVertex(
                        new Point3(corner.x() / UNIT, corner.y() / UNIT, corner.z() / UNIT),
                        corner.u() / UNIT,
                        corner.v() / UNIT));
                if (placed) {
                    places[i * 2] = corner.u() / UNIT;
                    places[i * 2 + 1] = corner.v() / UNIT;
                }
            }
            to.quads.add(MeshQuad.of(vertices, index, Optional.empty()));
            if (placed) to.places.add(asCasing ? null : places);
        }

        private PartLayer layer(MultimeshMaterial material, boolean glows) {
            if (glows) {
                return policy == EmissivePolicy.DECLARED
                        ? PartLayer.declared(LookSink.BLOOM)
                        : PartLayer.game(GameLayer.CUTOUT);
            }
            // fluid is translucent whatever a file says of other materials
            if (material.fluid()) return PartLayer.game(GameLayer.TRANSLUCENT);
            // a glowing face is drawn with the cube renderers' faces where emissive textures are off
            if (material.role() == LookSink.Surface.GLOW) return PartLayer.game(GameLayer.CUTOUT_MIPPED);
            return PartLayer.game(
                    switch (material.layer()) {
                        case SOLID -> GameLayer.SOLID;
                        case CUTOUT -> GameLayer.CUTOUT_MIPPED;
                        case TRANSLUCENT -> GameLayer.TRANSLUCENT;
                    });
        }
    }
}
