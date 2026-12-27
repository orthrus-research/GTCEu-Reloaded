package gregtech.client.renderer.look;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * Reads an {@code orthrus:multimesh/1} file, and refuses it whole for the first broken rule found. The work goes in the
 * format's steps: {@link MultimeshJson} reads the text, this class checks the words as it builds the model, and
 * {@link MultimeshChecks} what names refer to, the faces and the machine at every count.
 */
@SideOnly(Side.CLIENT)
final class MultimeshReader {

    private static final int BLOCK = 1024;

    /** How far a face of a body may stand out from its own cell. */
    private static final int REACH = 512;

    static final int LOW_CELL = -128;
    static final int HIGH_CELL = 127;

    /** Where every corner and pivot of a moving part lies, at every count. */
    static final int LOW_FAR = LOW_CELL * BLOCK;

    static final int HIGH_FAR = (HIGH_CELL + 1) * BLOCK;

    private static final int MAX_COUNT = 128;
    private static final int MAX_TICKS = 1_000_000;

    private static final String CASING = MultimeshMaterial.CASING;
    private static final String FLUID = MultimeshMaterial.FLUID;

    private MultimeshReader() {}

    /** @throws MultimeshRefusal for a file that the format refuses */
    static MultimeshFile parse(byte[] bytes) {
        Object root = MultimeshJson.parse(bytes);
        // first, so that a file of a later version is told by its version and not by its new words
        if (root instanceof Map<?, ?> map
                && map.containsKey("format")
                && !MultimeshFile.FORMAT.equals(map.get("format"))) {
            throw new MultimeshRefusal("format", "format", "is not " + MultimeshFile.FORMAT);
        }
        MultimeshFile file = file(root);
        MultimeshChecks.check(file);
        return file;
    }

    private static MultimeshFile file(Object value) {
        Map<String, Object> root =
                object(value, "file", List.of("format", "front", "names", "materials", "pieces", "sizes"), List.of());
        word(root.get("front"), "front", "north");
        Map<String, Object> names = object(
                root.get("names"), "names", List.of("values", "places", "classes", "tanks", "points"), List.of());
        List<String> values = names(names.get("values"), "names.values");
        List<String> places = names(names.get("places"), "names.places");
        List<String> classes = names(names.get("classes"), "names.classes");
        List<String> tanks = names(names.get("tanks"), "names.tanks");
        List<String> points = names(names.get("points"), "names.points");

        Map<String, MultimeshMaterial> materials = new LinkedHashMap<>();
        named(root.get("materials"), "materials")
                .forEach((name, material) -> materials.put(name, material(material, "materials." + name)));
        Map<String, MultimeshPiece> pieces = new LinkedHashMap<>();
        named(root.get("pieces"), "pieces").forEach((name, piece) -> pieces.put(name, piece(piece, "pieces." + name)));
        List<Object> listed = some(root.get("sizes"), "sizes");
        List<MultimeshSize> sizes = new ArrayList<>(listed.size());
        for (int i = 0; i < listed.size(); i++) sizes.add(size(listed.get(i), "sizes[" + i + "]"));

        return new MultimeshFile(
                values,
                places,
                classes,
                tanks,
                points,
                Collections.unmodifiableMap(materials),
                Collections.unmodifiableMap(pieces),
                List.copyOf(sizes));
    }

    private static MultimeshMaterial material(Object value, String where) {
        Map<String, Object> material =
                object(value, where, List.of("sprite", "role"), List.of("tint", "layer", "tank"));
        String sprite = text(material.get("sprite"), where);
        if (!sprite.equals(CASING) && !sprite.equals(FLUID) && !isSprite(sprite)) {
            throw bad("name", where, sprite + " is not a sprite");
        }
        LookSink.Surface role = choice(LookSink.Surface.class, material.get("role"), where);
        MultimeshMaterial.Layer layer = MultimeshMaterial.Layer.SOLID;
        if (material.containsKey("layer")) {
            layer = choice(MultimeshMaterial.Layer.class, material.get("layer"), where);
            if (role == LookSink.Surface.GLOW) throw bad("layer", where, "a glowing material names no layer");
        }
        Integer tint = null;
        if (material.containsKey("tint")) {
            String colour = text(material.get("tint"), where);
            if (!isTint(colour)) throw bad("name", where, colour + " is not a colour");
            tint = Integer.parseInt(colour, 1, 7, 16);
        }
        String tank = material.containsKey("tank") ? name(material.get("tank"), where + ".tank") : null;
        // a casing and a fluid are drawn as they are
        boolean changed =
                role != LookSink.Surface.PLAIN || material.containsKey("tint") || material.containsKey("layer");
        if (sprite.equals(CASING) && changed) {
            throw bad("casing", where, "the casing's material is plain, with no tint and no layer");
        }
        if (sprite.equals(FLUID)) {
            if (tank == null) throw bad("missing", where, "has no tank");
            if (changed) throw bad("fluid", where, "a fluid's material is plain, with no tint and no layer");
        } else if (tank != null) {
            throw bad("fluid", where, "only " + FLUID + " has a tank");
        }
        return new MultimeshMaterial(sprite, role, tint, layer, tank);
    }

    private static MultimeshPiece piece(Object value, String where) {
        Map<String, Object> piece = object(value, where, List.of("cells", "body", "moving", "points"), List.of());
        Map<String, Object> kinds = object(
                piece.get("cells"), where + ".cells", List.of(), List.of("slice", "own", "hatch", "open", "air"));
        Map<MultimeshPiece.CellKind, List<BlockPos>> cells = new EnumMap<>(MultimeshPiece.CellKind.class);
        kinds.forEach((kind, list) -> {
            String at = where + ".cells." + kind;
            List<Object> listed = list(list, at);
            List<BlockPos> read = new ArrayList<>(listed.size());
            for (int i = 0; i < listed.size(); i++) {
                read.add(vector(listed.get(i), at + "[" + i + "]", LOW_CELL, HIGH_CELL));
            }
            cells.put(MultimeshPiece.CellKind.valueOf(kind.toUpperCase(Locale.ROOT)), List.copyOf(read));
        });
        Set<BlockPos> open = new HashSet<>(cells.getOrDefault(MultimeshPiece.CellKind.OPEN, List.of()));
        List<Object> groups = list(piece.get("body"), where + ".body");
        List<MultimeshGroup> body = new ArrayList<>(groups.size());
        for (int i = 0; i < groups.size(); i++) {
            MultimeshGroup group = group(groups.get(i), where + ".body[" + i + "]", true, -REACH, BLOCK + REACH);
            body.add(group.stateGroup() ? group.lit(open.contains(group.cell())) : group);
        }
        List<Object> parts = list(piece.get("moving"), where + ".moving");
        List<MultimeshPart> moving = new ArrayList<>(parts.size());
        for (int i = 0; i < parts.size(); i++) moving.add(part(parts.get(i), where + ".moving[" + i + "]"));
        List<Object> placed = list(piece.get("points"), where + ".points");
        List<MultimeshPoint> points = new ArrayList<>(placed.size());
        for (int i = 0; i < placed.size(); i++) points.add(point(placed.get(i), where + ".points[" + i + "]"));
        return new MultimeshPiece(
                Collections.unmodifiableMap(cells), List.copyOf(body), List.copyOf(moving), List.copyOf(points));
    }

    private static MultimeshPoint point(Object value, String where) {
        Map<String, Object> point = object(value, where, List.of("name", "cell", "place", "toward"), List.of());
        String name = name(point.get("name"), where + ".name");
        BlockPos cell = vector(point.get("cell"), where + ".cell", LOW_CELL, HIGH_CELL);
        BlockPos place = vector(point.get("place"), where + ".place", 0, BLOCK);
        BlockPos toward = vector(point.get("toward"), where + ".toward", -BLOCK, BLOCK);
        if (toward.equals(BlockPos.ORIGIN)) throw bad("still", where, "the point faces no direction");
        return new MultimeshPoint(name, cell, place, toward);
    }

    private static MultimeshGroup group(Object value, String where, boolean inBody, int low, int high) {
        Map<String, Object> group =
                object(value, where, inBody ? List.of("cell", "faces") : List.of("faces"), List.of("when"));
        BlockPos cell = inBody ? vector(group.get("cell"), where + ".cell", LOW_CELL, HIGH_CELL) : null;
        MultimeshCondition when = group.containsKey("when") ? condition(group.get("when"), where + ".when") : null;
        Map<String, Object> materials = named(group.get("faces"), where + ".faces");
        if (materials.isEmpty()) throw bad("missing", where + ".faces", "is empty");
        Map<String, List<MultimeshFace>> faces = new LinkedHashMap<>();
        materials.forEach((material, list) -> {
            String at = where + ".faces." + material;
            List<Object> listed = some(list, at);
            List<MultimeshFace> read = new ArrayList<>(listed.size());
            for (int i = 0; i < listed.size(); i++) read.add(face(listed.get(i), at + "[" + i + "]", low, high));
            faces.put(material, List.copyOf(read));
        });
        return new MultimeshGroup(cell, when, Collections.unmodifiableMap(faces));
    }

    private static MultimeshFace face(Object value, String where, int low, int high) {
        List<Object> corners = list(value, where);
        if (corners.size() != 4) throw bad("corners", where, "has " + corners.size() + " corners, not 4");
        List<MultimeshFace.Corner> read = new ArrayList<>(4);
        for (Object corner : corners) {
            List<Object> numbers = sized(corner, where, 5);
            read.add(new MultimeshFace.Corner(
                    whole(numbers.get(0), where, low, high),
                    whole(numbers.get(1), where, low, high),
                    whole(numbers.get(2), where, low, high),
                    whole(numbers.get(3), where, 0, BLOCK),
                    whole(numbers.get(4), where, 0, BLOCK)));
        }
        return new MultimeshFace(List.copyOf(read), null);
    }

    private static MultimeshCondition condition(Object value, String where) {
        Map<String, Object> when = object(value, where, List.of(), List.of("state", "fitted", "empty"));
        if (when.isEmpty()) throw bad("missing", where, "names no condition");
        Set<MultimeshCondition.State> states = when.containsKey("state") ? states(when.get("state"), where) : null;
        String place = null;
        String type = null;
        if (when.containsKey("fitted")) {
            Map<String, Object> fitted =
                    object(when.get("fitted"), where + ".fitted", List.of("place"), List.of("class"));
            place = name(fitted.get("place"), where + ".fitted");
            if (fitted.containsKey("class")) type = name(fitted.get("class"), where + ".fitted");
        }
        String empty = when.containsKey("empty") ? name(when.get("empty"), where) : null;
        if (place != null && empty != null) {
            throw bad("when", where, "asks for a fitted and an empty place at once");
        }
        return new MultimeshCondition(states, place, type, empty);
    }

    private static MultimeshPart part(Object value, String where) {
        Map<String, Object> part =
                object(value, where, List.of("name", "light", "motion", "groups"), List.of("parent"));
        String name = name(part.get("name"), where + ".name");
        String parent = part.containsKey("parent") ? name(part.get("parent"), where + ".parent") : null;
        BlockPos light = vector(part.get("light"), where + ".light", LOW_CELL, HIGH_CELL);
        List<Object> listed = list(part.get("groups"), where + ".groups");
        List<MultimeshGroup> groups = new ArrayList<>(listed.size());
        for (int i = 0; i < listed.size(); i++) {
            groups.add(group(listed.get(i), where + ".groups[" + i + "]", false, LOW_FAR, HIGH_FAR));
        }
        return new MultimeshPart(
                name, parent, light, motion(part.get("motion"), where + ".motion"), List.copyOf(groups));
    }

    /** The keys of a motion and of a driver depend on their kind, which is therefore read first. */
    private static <E extends Enum<E>> E kind(Class<E> kinds, Object value, String where) {
        if (!(value instanceof Map<?, ?> map)) throw bad("type", where, "is not an object");
        if (!map.containsKey("kind")) throw bad("missing", where, "has no kind");
        return choice(kinds, map.get("kind"), where);
    }

    private static MultimeshMotion motion(Object value, String where) {
        MultimeshMotion.Kind kind = kind(MultimeshMotion.Kind.class, value, where);
        List<String> need = switch (kind) {
            case TURN -> List.of("kind", "driver", "pivot", "axis");
            case SWING -> List.of("kind", "driver", "pivot", "axis", "degrees");
            case SLIDE -> List.of("kind", "driver", "amount");
            case STRETCH -> List.of("kind", "driver", "pivot", "axis");
        };
        Map<String, Object> motion =
                object(value, where, need, kind == MultimeshMotion.Kind.SLIDE ? List.of("each") : List.of());
        BlockPos pivot = null;
        BlockPos axis = null;
        BlockPos amount = null;
        BlockPos each = null;
        int degrees = 0;
        if (kind == MultimeshMotion.Kind.SLIDE) {
            amount = vector(motion.get("amount"), where + ".amount", LOW_FAR, HIGH_FAR);
            each = motion.containsKey("each")
                    ? vector(motion.get("each"), where + ".each", LOW_FAR, HIGH_FAR)
                    : BlockPos.ORIGIN;
            if (amount.equals(BlockPos.ORIGIN) && each.equals(BlockPos.ORIGIN)) {
                throw bad("still", where, "the slide goes nowhere");
            }
        } else {
            pivot = vector(motion.get("pivot"), where + ".pivot", LOW_FAR, HIGH_FAR);
            axis = vector(motion.get("axis"), where + ".axis", -BLOCK, BLOCK);
            if (axis.equals(BlockPos.ORIGIN)) throw bad("still", where, "the axis has no direction");
            if (kind == MultimeshMotion.Kind.STRETCH
                    && (axis.getX() == 0 ? 0 : 1) + (axis.getY() == 0 ? 0 : 1) + (axis.getZ() == 0 ? 0 : 1) != 1) {
                throw bad("stretch", where, "the axis of a stretch is not along x, y or z");
            }
            if (kind == MultimeshMotion.Kind.SWING) {
                degrees = whole(motion.get("degrees"), where + ".degrees", 1, 360);
            }
        }
        MultimeshDriver driver = driver(motion.get("driver"), where + ".driver", kind);
        return new MultimeshMotion(kind, pivot, axis, degrees, amount, each, driver);
    }

    private static MultimeshDriver driver(Object value, String where, MultimeshMotion.Kind motion) {
        MultimeshDriver.Kind kind = kind(MultimeshDriver.Kind.class, value, where);
        List<String> need = switch (kind) {
            case CLOCK -> List.of("kind", "period", "in");
            case PROGRESS -> List.of("kind", "times");
            case POSE -> List.of("kind", "at", "travel");
            case VALUE -> List.of("kind", "name");
        };
        List<String> may = kind == MultimeshDriver.Kind.CLOCK ? List.of("phase", "offset") : List.of();
        Map<String, Object> driver = object(value, where, need, may);
        if (motion == MultimeshMotion.Kind.TURN
                && (kind == MultimeshDriver.Kind.POSE || kind == MultimeshDriver.Kind.VALUE)) {
            throw bad("driver", where, "a turn cannot follow a " + kind.name().toLowerCase(Locale.ROOT));
        }
        int ticks = 0;
        int phase = 0;
        int offset = 0;
        Set<MultimeshCondition.State> in = null;
        Map<MultimeshCondition.State, Integer> at = null;
        String name = null;
        switch (kind) {
            case CLOCK -> {
                ticks = whole(driver.get("period"), where + ".period", 1, MAX_TICKS);
                in = states(driver.get("in"), where + ".in");
                if (driver.containsKey("phase")) phase = whole(driver.get("phase"), where + ".phase", 0, BLOCK - 1);
                if (driver.containsKey("offset")) offset = whole(driver.get("offset"), where + ".offset", 0, BLOCK - 1);
            }
            case PROGRESS -> ticks = whole(driver.get("times"), where + ".times", 1, MAX_TICKS);
            case POSE -> {
                ticks = whole(driver.get("travel"), where + ".travel", 1, MAX_TICKS);
                at = pose(driver.get("at"), where + ".at");
            }
            case VALUE -> name = name(driver.get("name"), where + ".name");
        }
        return new MultimeshDriver(kind, ticks, phase, offset, in, at, name);
    }

    private static Map<MultimeshCondition.State, Integer> pose(Object value, String where) {
        Map<String, Object> read = object(value, where, List.of("idle", "active", "paused"), List.of());
        Map<MultimeshCondition.State, Integer> at = new EnumMap<>(MultimeshCondition.State.class);
        read.forEach((state, fraction) -> at.put(
                MultimeshCondition.State.valueOf(state.toUpperCase(Locale.ROOT)),
                whole(fraction, where + "." + state, 0, BLOCK)));
        return Collections.unmodifiableMap(at);
    }

    private static MultimeshSize size(Object value, String where) {
        Map<String, Object> size = object(value, where, List.of("count", "pieces"), List.of("repeat", "step"));
        List<Object> count = sized(size.get("count"), where + ".count", 2);
        int low = whole(count.get(0), where + ".count", 0, MAX_COUNT);
        int high = whole(count.get(1), where + ".count", 0, MAX_COUNT);
        List<Object> listed = some(size.get("pieces"), where + ".pieces");
        List<String> pieces = new ArrayList<>(listed.size());
        for (Object piece : listed) pieces.add(name(piece, where + ".pieces"));
        String repeat = size.containsKey("repeat") ? name(size.get("repeat"), where + ".repeat") : null;
        BlockPos step =
                size.containsKey("step") ? vector(size.get("step"), where + ".step", LOW_CELL, HIGH_CELL) : null;
        if ((repeat == null) != (step == null)) throw bad("missing", where, "has one of repeat and step only");
        return new MultimeshSize(low, high, List.copyOf(pieces), repeat, step);
    }

    // the words

    /** @return an object with these keys and no others */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> object(Object value, String where, List<String> need, List<String> may) {
        if (!(value instanceof Map<?, ?> map)) throw bad("type", where, "is not an object");
        for (Object key : map.keySet()) {
            if (!need.contains(key) && !may.contains(key)) throw bad("word", where, "unknown key " + key);
        }
        for (String key : need) {
            if (!map.containsKey(key)) throw bad("missing", where, "has no " + key);
        }
        return (Map<String, Object>) map;
    }

    /** @return an object whose keys are names */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> named(Object value, String where) {
        if (!(value instanceof Map<?, ?> map)) throw bad("type", where, "is not an object");
        for (Object key : map.keySet()) name(key, where);
        return (Map<String, Object>) map;
    }

    @SuppressWarnings("unchecked")
    private static List<Object> list(Object value, String where) {
        if (!(value instanceof List<?>)) throw bad("type", where, "is not a list");
        return (List<Object>) value;
    }

    private static List<Object> some(Object value, String where) {
        List<Object> list = list(value, where);
        if (list.isEmpty()) throw bad("missing", where, "is empty");
        return list;
    }

    private static List<Object> sized(Object value, String where, int size) {
        List<Object> list = list(value, where);
        if (list.size() != size) throw bad("type", where, "has " + list.size() + " entries, not " + size);
        return list;
    }

    private static String text(Object value, String where) {
        if (!(value instanceof String text)) throw bad("type", where, "is not a text");
        return text;
    }

    private static String name(Object value, String where) {
        String name = text(value, where);
        boolean ok = !name.isEmpty() && name.charAt(0) >= 'a' && name.charAt(0) <= 'z';
        for (int i = 1; ok && i < name.length(); i++) {
            char c = name.charAt(i);
            ok = c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '_';
        }
        if (!ok) throw bad("name", where, name + " is not a name");
        return name;
    }

    /** A list of different names, possibly empty. */
    private static List<String> names(Object value, String where) {
        List<Object> list = list(value, where);
        Set<String> names = new HashSet<>();
        List<String> read = new ArrayList<>(list.size());
        for (Object one : list) {
            String name = name(one, where);
            if (!names.add(name)) throw bad("twice", where, name + " stands twice");
            read.add(name);
        }
        return List.copyOf(read);
    }

    private static void word(Object value, String where, String... words) {
        String word = text(value, where);
        if (!Arrays.asList(words).contains(word)) throw bad("word", where, "unknown word " + word);
    }

    /** @return the constant whose name in lower case the file gives */
    private static <E extends Enum<E>> E choice(Class<E> type, Object value, String where) {
        String word = text(value, where);
        for (E constant : type.getEnumConstants()) {
            if (constant.name().toLowerCase(Locale.ROOT).equals(word)) return constant;
        }
        throw bad("word", where, "unknown word " + word);
    }

    /** A list of different states, at least one. */
    private static Set<MultimeshCondition.State> states(Object value, String where) {
        Set<MultimeshCondition.State> states = EnumSet.noneOf(MultimeshCondition.State.class);
        for (Object one : some(value, where)) {
            MultimeshCondition.State state = choice(MultimeshCondition.State.class, one, where);
            if (!states.add(state)) throw bad("twice", where, one + " stands twice");
        }
        return Collections.unmodifiableSet(states);
    }

    private static int whole(Object value, String where, int low, int high) {
        if (!(value instanceof Long number)) throw bad("type", where, "is not a whole number");
        if (number < low || number > high) throw bad("range", where, "is not in " + low + " to " + high);
        return number.intValue();
    }

    private static BlockPos vector(Object value, String where, int low, int high) {
        List<Object> numbers = sized(value, where, 3);
        return new BlockPos(
                whole(numbers.get(0), where, low, high),
                whole(numbers.get(1), where, low, high),
                whole(numbers.get(2), where, low, high));
    }

    private static boolean isSprite(String sprite) {
        int colon = sprite.indexOf(':');
        if (colon < 0 || !isSegment(sprite.substring(0, colon))) return false;
        for (String segment : sprite.substring(colon + 1).split("/", -1)) {
            if (!isSegment(segment) || segment.chars().allMatch(c -> c == '.')) return false;
        }
        return true;
    }

    private static boolean isSegment(String segment) {
        return !segment.isEmpty()
                && segment.chars()
                        .allMatch(
                                c -> c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '_' || c == '.' || c == '-');
    }

    private static boolean isTint(String tint) {
        return tint.length() == 7
                && tint.charAt(0) == '#'
                && tint.chars().skip(1).allMatch(c -> c >= '0' && c <= '9' || c >= 'a' && c <= 'f');
    }

    private static MultimeshRefusal bad(String rule, String where, String problem) {
        return new MultimeshRefusal(rule, where, problem);
    }
}
