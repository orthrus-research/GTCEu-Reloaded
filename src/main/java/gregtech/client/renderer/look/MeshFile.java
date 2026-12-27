package gregtech.client.renderer.look;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.orthlib.api.geometry.Point3;
import java.io.Reader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.util.EnumFacing;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.Nullable;

/**
 * A machine's mesh as its file holds it: the faces of its parts, authored with the machine's front to the north, and
 * the sprites they draw. Reading a file checks it: a bad face must never reach the bake, which stops the game.
 * {@link Meshes} holds the files read.
 *
 * <p>A file may instead name a {@code parent} mesh and replace some of its sprites by their keys: it draws the parent's
 * faces. The parent cannot have a parent itself.
 *
 * <p>Under {@code unpainted} a file may give, for some of its sprite keys, the sprite drawn in that key's place while
 * the machine has no paint of its own, with no tint. A file with a parent may replace the parent's entries by key.
 *
 * @param sprites   the sprite id of each sprite key
 * @param unpainted the sprite id of each sprite key that is drawn differently on an unpainted machine
 * @param parts     the faces of each of the {@link #PARTS}
 */
@SideOnly(Side.CLIENT)
record MeshFile(Map<String, String> sprites, Map<String, String> unpainted, Map<String, List<Face>> parts) {

    static final String FORMAT = "orthrus:mesh/1";

    /** The parts a file holds: what is always drawn, and the front and the top, open or covered by a plate. */
    static final List<String> PARTS = List.of("body", "front_open", "front_plate", "top_open", "top_plate");

    private static final Set<String> CHILD_KEYS = Set.of("format", "parent", "sprites", "unpainted");

    private static final double GRID = 1 << 24;

    /** The most faces a file may hold. */
    static final int MAX_FACES = 128;

    /**
     * One face.
     *
     * @param corners its corners within the block
     * @param uvs     its corners' texture coordinates, from 0 to 1
     * @param sprite  the key of its sprite in {@link MeshFile#sprites()}
     * @param active  whether it is drawn only while the machine works or only while it does not, or {@code null} for a
     *                face drawn always
     * @param cull    the side whose neighbour hides it, or {@code null} for a face never hidden
     */
    record Face(
            List<Point3> corners,
            double[][] uvs,
            String sprite,
            LookSink.Surface surface,
            @Nullable Boolean active,
            @Nullable EnumFacing cull) {}

    /**
     * Reads a mesh, checking every face as the bake would.
     *
     * @param parents gives the mesh of a parent's name, or is {@code null} where a parent is not allowed
     * @throws RuntimeException for a file the looks cannot be baked from
     */
    static MeshFile parse(Reader reader, @Nullable Function<String, MeshFile> parents) {
        JsonObject root = new JsonParser().parse(reader).getAsJsonObject();
        check(FORMAT.equals(root.get("format").getAsString()), "format is not " + FORMAT);
        if (root.has("parent")) return child(root, parents);
        check("north".equals(root.get("front").getAsString()), "front is not north");
        Map<String, String> sprites = sprites(root.getAsJsonObject("sprites"));
        JsonObject named = root.getAsJsonObject("parts");
        Set<String> names = keys(named);
        check(names.equals(Set.copyOf(PARTS)), "parts are " + names + ", not " + PARTS);
        Map<String, List<Face>> parts = new LinkedHashMap<>();
        int faces = 0;
        for (String part : PARTS) {
            List<Face> read = new ArrayList<>();
            for (JsonElement face : named.getAsJsonArray(part)) {
                read.add(face(face.getAsJsonObject(), sprites));
            }
            faces += read.size();
            parts.put(part, List.copyOf(read));
        }
        check(faces <= MAX_FACES, faces + " faces, more than " + MAX_FACES);
        Map<String, String> unpainted = new LinkedHashMap<>();
        if (root.has("unpainted")) {
            sprites(root.getAsJsonObject("unpainted")).forEach((key, id) -> {
                check(sprites.containsKey(key), "there is no sprite " + key);
                unpainted.put(key, id);
            });
        }
        return new MeshFile(Map.copyOf(sprites), Map.copyOf(unpainted), Map.copyOf(parts));
    }

    /** A file that draws its parent's faces with some sprites of its own. */
    private static MeshFile child(JsonObject root, @Nullable Function<String, MeshFile> parents) {
        check(parents != null, "a parent cannot have a parent");
        for (String key : keys(root)) {
            check(CHILD_KEYS.contains(key), "a file with a parent cannot give " + key);
        }
        String name = root.get("parent").getAsString();
        check(name.matches("[a-z0-9_]+"), "bad parent name " + name);
        MeshFile parent = parents.apply(name);
        Map<String, String> sprites = replaced(parent.sprites(), root, "sprites");
        return new MeshFile(sprites, replaced(parent.unpainted(), root, "unpainted"), parent.parts());
    }

    /** The parent's sprites of a kind, with those the child gives under that name in place of them. */
    private static Map<String, String> replaced(Map<String, String> parent, JsonObject child, String name) {
        Map<String, String> merged = new LinkedHashMap<>(parent);
        if (child.has(name)) {
            sprites(child.getAsJsonObject(name)).forEach((key, id) -> {
                check(merged.containsKey(key), "the parent has no " + name + " entry " + key);
                merged.put(key, id);
            });
        }
        return Map.copyOf(merged);
    }

    /** @return every sprite the file draws, painted or not */
    Stream<String> textures() {
        return Stream.concat(sprites.values().stream(), unpainted.values().stream());
    }

    private static Set<String> keys(JsonObject object) {
        return object.entrySet().stream().map(Map.Entry::getKey).collect(Collectors.toSet());
    }

    private static Map<String, String> sprites(JsonObject object) {
        Map<String, String> sprites = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> sprite : object.entrySet()) {
            String id = sprite.getValue().getAsString();
            check(id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+"), "bad sprite id " + id);
            sprites.put(sprite.getKey(), id);
        }
        return sprites;
    }

    private static Face face(JsonObject face, Map<String, String> sprites) {
        String sprite = face.get("sprite").getAsString();
        check(sprites.containsKey(sprite), "unknown sprite " + face.get("sprite"));
        LookSink.Surface surface = switch (face.get("role").getAsString()) {
            case "paint" -> LookSink.Surface.PAINT;
            case "plain" -> LookSink.Surface.PLAIN;
            case "glow" -> LookSink.Surface.GLOW;
            default -> throw new IllegalArgumentException("unknown role " + face.get("role"));
        };
        Boolean active = null;
        if (face.has("state")) {
            String state = face.get("state").getAsString();
            check(state.equals("idle") || state.equals("active"), "unknown state " + state);
            active = state.equals("active");
        }
        EnumFacing cull = null;
        if (face.has("cull")) {
            cull = EnumFacing.byName(face.get("cull").getAsString());
            check(cull != null, "unknown side " + face.get("cull"));
        }
        double[][] at = corners(face.getAsJsonArray("at"), 3);
        List<Point3> points = new ArrayList<>(4);
        for (double[] p : at) points.add(atFloats(p[0], p[1], p[2]));
        Face read = new Face(List.copyOf(points), corners(face.getAsJsonArray("uv"), 2), sprite, surface, active, cull);
        LookSink.quad(read.corners(), read.uvs(), 0, read.cull()); // refuses corners that are not a flat convex face
        return read;
    }

    /**
     * A point as the bake holds it, on a grid of 2^-24 of a block: every such coordinate within the block is exact in
     * float, turns to another, and gives exact cross products in double, so that a face is flat here, turned and in the
     * bake alike.
     */
    static Point3 atFloats(double x, double y, double z) {
        return new Point3(onGrid(x), onGrid(y), onGrid(z));
    }

    private static double onGrid(double coordinate) {
        return Math.rint(coordinate * GRID) / GRID;
    }

    /** Four corners of {@code size} numbers, each given in sixteenths and returned in wholes. */
    private static double[][] corners(JsonArray array, int size) {
        check(array.size() == 4, "a face has " + array.size() + " corners, not 4");
        double[][] corners = new double[4][size];
        for (int i = 0; i < 4; i++) {
            JsonArray corner = array.get(i).getAsJsonArray();
            check(corner.size() == size, "a corner has " + corner.size() + " numbers, not " + size);
            for (int k = 0; k < size; k++) {
                double value = corner.get(k).getAsDouble();
                check(value >= 0 && value <= 16, value + " is outside 0..16");
                corners[i][k] = value / 16;
            }
        }
        return corners;
    }

    private static void check(boolean holds, String problem) {
        if (!holds) throw new IllegalArgumentException(problem);
    }
}
