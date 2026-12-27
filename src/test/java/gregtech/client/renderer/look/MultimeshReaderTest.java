package gregtech.client.renderer.look;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.ByteArrayInputStream;
import java.io.FileNotFoundException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/** Multimesh files are accepted or refused as the format says, and read as it says. */
class MultimeshReaderTest {

    private static final ResourceLocation FILE = new ResourceLocation("gregtech:multimeshes/test.json");

    private static final String FACE = "[[0,0,0,0,0],[0,1024,0,0,1024],[1024,1024,0,1024,1024],[1024,0,0,1024,0]]";

    private static final String NO_NAMES =
            "{\"values\": [], \"places\": [], \"classes\": [], \"tanks\": [], \"points\": []}";

    /** The least file the format accepts. */
    private static final String SMALL = "{\"format\": \"orthrus:multimesh/1\", \"front\": \"north\","
            + " \"names\": {\"values\": [], \"places\": [], \"classes\": [], \"tanks\": [], \"points\": []},"
            + " \"materials\": {\"m\": {\"sprite\": \"@casing\", \"role\": \"plain\"}},"
            + " \"pieces\": {\"p\": {\"cells\": {\"own\": [[0,0,0]], \"slice\": [[1,0,0]]},"
            + " \"body\": [{\"cell\": [1,0,0], \"faces\": {\"m\": [" + FACE + "]}}], \"moving\": [], \"points\": []}},"
            + " \"sizes\": [{\"count\": [0,0], \"pieces\": [\"p\"]}]}";

    private static MultimeshFile parse(String text) {
        return MultimeshReader.parse(text.getBytes(StandardCharsets.UTF_8));
    }

    private static void assertRefused(String rule, String text) {
        MultimeshRefusal refusal = assertThrows(MultimeshRefusal.class, () -> parse(text), text);
        assertEquals(rule, refusal.rule(), refusal.getMessage());
    }

    private static String small(String part, String instead) {
        assertTrue(SMALL.contains(part), part);
        return SMALL.replace(part, instead);
    }

    @Test
    void theCopiedSamplesAreAllThereAndAllJudged() throws Exception {
        Path folder = Path.of(MultimeshReaderTest.class
                        .getResource(MultimeshSamples.FOLDER + "verdicts.json")
                        .toURI())
                .getParent();
        for (String which : List.of("accepted", "refused")) {
            Set<String> listed = new TreeSet<>();
            for (JsonElement verdict : MultimeshSamples.verdicts(which)) {
                listed.add(verdict.getAsJsonObject().get("file").getAsString());
            }
            try (Stream<Path> files = Files.list(folder.resolve(which))) {
                assertEquals(
                        listed,
                        new TreeSet<>(files.map(file -> which + "/" + file.getFileName())
                                .toList()));
            }
        }
        assertEquals(25, MultimeshSamples.verdicts("accepted").size());
        assertEquals(107, MultimeshSamples.verdicts("refused").size());
    }

    @TestFactory
    Stream<DynamicTest> refusedSamples() {
        return MultimeshSamples.verdicts("refused").asList().stream()
                .map(JsonElement::getAsJsonObject)
                .map(verdict -> {
                    String file = verdict.get("file").getAsString();
                    return DynamicTest.dynamicTest(file, () -> {
                        MultimeshRefusal refusal = assertThrows(
                                MultimeshRefusal.class, () -> MultimeshReader.parse(MultimeshSamples.bytes(file)));
                        assertEquals(verdict.get("rule").getAsString(), refusal.rule(), refusal.getMessage());
                    });
                });
    }

    @TestFactory
    Stream<DynamicTest> acceptedSamples() {
        return MultimeshSamples.verdicts("accepted").asList().stream()
                .map(JsonElement::getAsJsonObject)
                .map(verdict -> {
                    String file = verdict.get("file").getAsString();
                    return DynamicTest.dynamicTest(file, () -> {
                        MultimeshFile model = MultimeshReader.parse(MultimeshSamples.bytes(file));
                        for (JsonElement expected : verdict.getAsJsonArray("at")) {
                            assertFacts(expected.getAsJsonObject(), model);
                        }
                    });
                });
    }

    private static void assertFacts(JsonObject expected, MultimeshFile model) {
        int count = expected.get("count").getAsInt();
        MultimeshMachine machine = model.at(count);
        assertNotNull(machine);

        Map<String, Integer> cells = new TreeMap<>();
        for (MultimeshPiece.CellKind kind : machine.cells().values()) {
            cells.merge(kind.name().toLowerCase(java.util.Locale.ROOT), 1, Integer::sum);
        }
        Map<String, Integer> wanted = new TreeMap<>();
        expected.getAsJsonObject("cells")
                .entrySet()
                .forEach(entry -> wanted.put(entry.getKey(), entry.getValue().getAsInt()));
        assertEquals(wanted, cells);

        int faces = 0;
        int moving = 0;
        int[] low = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE};
        int[] high = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (MultimeshPlaced placed : machine.pieces()) {
            moving += placed.piece().moving().size();
            for (MultimeshGroup group : placed.piece().body()) {
                faces += group.size();
                BlockPos cell = group.cell().add(placed.shift());
                int[] origin = {cell.getX(), cell.getY(), cell.getZ()};
                group.faces()
                        .values()
                        .forEach(list -> list.forEach(face -> face.corners().forEach(corner -> {
                            int[] at = {corner.x(), corner.y(), corner.z()};
                            for (int k = 0; k < 3; k++) {
                                low[k] = Math.min(low[k], at[k] + origin[k] * 1024);
                                high[k] = Math.max(high[k], at[k] + origin[k] * 1024);
                            }
                        })));
            }
        }
        assertEquals(expected.get("faces").getAsInt(), faces);
        assertEquals(expected.get("moving").getAsInt(), moving);
        List<String> points = new ArrayList<>();
        if (expected.has("points")) {
            for (JsonElement one : expected.getAsJsonArray("points")) {
                JsonObject point = one.getAsJsonObject();
                points.add(
                        point.get("name").getAsString() + point.get("cell") + point.get("place") + point.get("toward"));
            }
        }
        assertEquals(
                points,
                machine.points().stream()
                        .map(point -> point.name() + text(point.cell()) + text(point.place()) + text(point.toward()))
                        .toList());
        List<String> handed = new ArrayList<>();
        if (expected.has("handed")) {
            for (JsonElement one : expected.getAsJsonArray("handed")) {
                JsonObject face = one.getAsJsonObject();
                handed.add(face.get("cell") + face.get("side").getAsString());
            }
        }
        assertEquals(
                handed,
                machine.handed().stream()
                        .map(face -> text(face.cell()) + letter(face.side()))
                        .toList());

        if (expected.get("box").isJsonNull()) {
            assertEquals(0, faces);
            return;
        }
        JsonArray box = expected.getAsJsonArray("box");
        for (int k = 0; k < 3; k++) {
            assertEquals(box.get(0).getAsJsonArray().get(k).getAsInt(), low[k]);
            assertEquals(box.get(1).getAsJsonArray().get(k).getAsInt(), high[k]);
        }
    }

    private static String text(BlockPos pos) {
        return "[" + pos.getX() + "," + pos.getY() + "," + pos.getZ() + "]";
    }

    /** The format's letter for a side. */
    private static String letter(EnumFacing side) {
        return String.valueOf("DUNSWE".charAt(side.getIndex()));
    }

    @Test
    void theModelCannotBeChanged() {
        MultimeshFile model = MultimeshReader.parse(MultimeshSamples.bytes("accepted/drum.json"));
        MultimeshPiece piece = model.pieces().values().iterator().next();
        assertThrows(UnsupportedOperationException.class, () -> model.pieces().clear());
        assertThrows(
                UnsupportedOperationException.class, () -> model.materials().clear());
        assertThrows(UnsupportedOperationException.class, () -> model.sizes().clear());
        assertThrows(UnsupportedOperationException.class, () -> piece.cells().clear());
        assertThrows(UnsupportedOperationException.class, () -> piece.body().clear());
        assertThrows(
                UnsupportedOperationException.class, () -> model.at(1).cells().clear());
        assertThrows(
                UnsupportedOperationException.class, () -> model.at(1).handed().clear());
        assertThrows(
                UnsupportedOperationException.class, () -> model.at(1).points().clear());
        assertThrows(UnsupportedOperationException.class, () -> model.tanks().clear());
        assertThrows(UnsupportedOperationException.class, () -> model.points().clear());
        assertThrows(UnsupportedOperationException.class, () -> piece.points().clear());
        assertNull(model.at(128));
    }

    @Test
    void jsonIsStrict() {
        parse(SMALL);
        assertRefused("json", "\uFEFF" + SMALL);
        assertRefused("json", SMALL + " {}");
        assertRefused("json", small("\"front\": \"north\",", "\"front\": \"north\", \"front\": \"north\","));
        assertRefused("json", small("\"front\": \"north\",", "\"front\": \"north\", \"notes\": 1, \"notes\": 2,"));
        assertRefused("json", small("\"front\": \"north\",", "\"front\": \"north\", \"notes\": {\"a\":1,\"a\":2},"));
        assertRefused("json", small("\"front\": \"north\",", "\"front\": \"north\", \"notes\": \"\\ud800\","));
        assertRefused("json", small("\"front\": \"north\",", "\"front\": \"north\", \"notes\": {\"\\udc00\": 1},"));
        for (String bad : List.of("[1,]", "01", "1.", "-", "NaN", "'a'", "\"\t\"", "\"\\x\"", "/* */ 1", "tru")) {
            assertRefused("json", small("\"front\": \"north\",", "\"front\": \"north\", \"notes\": " + bad + ","));
        }
        byte[] latin = small("\"front\": \"north\",", "\"front\": \"north\", \"notes\": \"é\",")
                .getBytes(StandardCharsets.ISO_8859_1);
        assertEquals(
                "json",
                assertThrows(MultimeshRefusal.class, () -> MultimeshReader.parse(latin))
                        .rule());
        for (String number : List.of("-0", "1.0", "1e0", "true", "null", "\"1\"")) {
            assertRefused("type", small("\"cell\": [1,0,0]", "\"cell\": [1,0," + number + "]"));
        }
        assertRefused("range", small("\"cell\": [1,0,0]", "\"cell\": [1,0," + "9".repeat(40) + "]"));
    }

    @Test
    void notesAreLeftOutWhereverAnObjectStands() {
        String noted = "\"front\": \"north\", \"notes\": {\"any\": [1.5, -0, null, \"\\ud83d\\ude00\"]},";
        assertEquals(parse(SMALL), parse(small("\"front\": \"north\",", noted)));
        assertEquals(parse(SMALL), parse(small("\"cell\": [1,0,0],", "\"cell\": [1,0,0], \"notes\": [],")));
        assertEquals(parse(SMALL), parse(small("\"materials\": {", "\"materials\": {\"notes\": 3, ")));
    }

    @Test
    void anotherVersionIsToldAlone() {
        assertRefused("format", "{\"format\": \"orthrus:multimesh/2\", \"new\": 1}");
        assertRefused("format", "{\"format\": 1}");
        assertRefused("type", "[]");
        assertRefused("missing", "{}");
    }

    @Test
    void aBadOrMissingFileGivesNoModel() {
        assertNotNull(Multimeshes.read(file -> stream(SMALL), FILE));
        assertNull(Multimeshes.read(file -> stream("{"), FILE));
        assertNull(Multimeshes.read(file -> stream(""), FILE));
        assertNull(Multimeshes.read(
                file -> {
                    throw new FileNotFoundException();
                },
                FILE));
        assertNull(Multimeshes.read(
                file -> {
                    throw new IllegalStateException("broken pack");
                },
                FILE));
    }

    private static ByteArrayInputStream stream(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void listsAndObjectsStandAtMostThirtyTwoDeep() {
        // the file's own object is the first of the 32
        for (int depth : new int[] {31, 32, 200_000}) {
            String lists = "[".repeat(depth) + "]".repeat(depth);
            String objects = "{\"a\":".repeat(depth) + "1" + "}".repeat(depth);
            for (String deep : List.of(lists, objects)) {
                String noted = small("\"front\": \"north\",", "\"front\": \"north\", \"notes\": " + deep + ",");
                if (depth == 31) parse(noted);
                else assertRefused("json", noted);
            }
        }
        assertRefused("json", "[".repeat(MultimeshJson.MAX_BYTES));
    }

    /** The samples of the limit on the size of a file are too large to keep, and are made here. */
    @Test
    void aFileOfMoreThanFourMebibytesIsRefused() {
        byte[] file = MultimeshSamples.bytes("accepted/casing.json");
        byte[] largest = Arrays.copyOf(file, 4_194_304);
        Arrays.fill(largest, file.length, largest.length, (byte) ' ');
        assertEquals(MultimeshReader.parse(file), MultimeshReader.parse(largest));
        byte[] larger = Arrays.copyOf(largest, largest.length + 1);
        larger[largest.length] = ' ';
        assertEquals(
                "budget",
                assertThrows(MultimeshRefusal.class, () -> MultimeshReader.parse(larger))
                        .rule());
        assertNotNull(Multimeshes.read(at -> new ByteArrayInputStream(largest), FILE));
        assertNull(Multimeshes.read(at -> new ByteArrayInputStream(larger), FILE));
    }

    /**
     * Faces of a state group take their light from the cell they stand in as relief, else from their own if it is open,
     * else from the one beyond the side they face, and keep that cell when the machine turns.
     */
    @Test
    void theFacesOfAStateGroupKnowTheirLight() {
        String top = "[[0,1024,0,0,0],[0,1024,1024,0,1024],[1024,1024,1024,1024,1024],[1024,1024,0,1024,0]]";
        String above = "[[0,1152,0,0,0],[0,1152,1024,0,1024],[1024,1152,1024,1024,1024],[1024,1152,0,1024,0]]";
        String text = small(
                "\"faces\": {\"m\": [" + FACE + "]}}]",
                "\"when\": {\"state\": [\"active\"]}, \"faces\": {\"m\": [" + top + "," + above + "]}}]");
        assertEquals(List.of(new BlockPos(0, 1, 0), new BlockPos(0, 1, 0)), lights(parse(text)));
        String open = text.replace("\"slice\": [[1,0,0]]", "\"open\": [[1,0,0]]");
        assertEquals(List.of(BlockPos.ORIGIN, new BlockPos(0, 1, 0)), lights(parse(open)));
        MultimeshTurn turn = MultimeshTurn.of(EnumFacing.UP, EnumFacing.EAST, false);
        assertEquals(
                List.of(BlockPos.ORIGIN, turn.vector(new BlockPos(0, 1, 0))),
                lights(parse(open).turned(turn)));
        // a slope that faces up as much as back takes its light from above
        String slope = "[[0,1024,0,0,0],[0,0,1024,0,1024],[1024,0,1024,1024,1024],[1024,1024,0,1024,0]]";
        assertEquals(List.of(new BlockPos(0, 1, 0)), lights(parse(text.replace(top + "," + above, slope))));
        MultimeshGroup group = parse(text).pieces().get("p").body().get(0);
        assertTrue(group.stateGroup());
        // without a state it is the block's, and takes no light of its own
        MultimeshGroup still = parse(SMALL).pieces().get("p").body().get(0);
        assertFalse(still.stateGroup());
        assertNull(still.faces().get("m").get(0).light());
    }

    private static List<BlockPos> lights(MultimeshFile model) {
        return model.pieces().get("p").body().get(0).faces().get("m").stream()
                .map(MultimeshFace::light)
                .toList();
    }

    @Test
    void theSlowestFileIsCheckedInTime() {
        // a layer of 64 by 64 repeated up to 127 times, and another moved along and put down anew at every count
        String text = "{\"format\": \"orthrus:multimesh/1\", \"front\": \"north\","
                + " \"names\": " + NO_NAMES + ", \"materials\": {},"
                + " \"pieces\": {\"c\": " + piece("own", List.of("[0,0,0]")) + ", \"r\": " + piece("slice", layer(0, 1))
                + ", \"t\": " + piece("slice", layer(-64, 0)) + "},"
                + " \"sizes\": [{\"count\": [0,127], \"pieces\": [\"c\", \"r\", \"t\"], \"repeat\": \"r\","
                + " \"step\": [0,0,1]}]}";
        MultimeshFile model = assertTimeoutPreemptively(Duration.ofSeconds(5), () -> parse(text));
        assertEquals(1 + 128 * 4096, model.at(127).cells().size());
    }

    /** Names chosen so that all of them have one hash, which "c0" and "an" share: looking them up must not go by it. */
    @Test
    void namesOfOneHashAreLookedUpInTime() {
        List<String> names = new ArrayList<>(105000);
        for (int i = 0; i < 105000; i++) {
            StringBuilder name = new StringBuilder(34);
            for (int bit = 16; bit >= 0; bit--) name.append((i >> bit & 1) == 0 ? "c0" : "an");
            names.add("\"" + name + "\"");
        }
        String text = small("\"values\": []", "\"values\": [" + String.join(",", names) + "]");
        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> assertRefused("declared", text));
    }

    /** Faces chosen so that thousands of different groups have one hash: counting them must not go by it. */
    @Test
    void groupsOfOneHashAreCountedInTime() {
        List<String> groups = new ArrayList<>(20000);
        for (int i = 0; i < 20000; i++) {
            int[][] points = {{0, 0, 0}, {0, 1024, 0}, {1024, 1024, 0}, {1024, 0, 0}};
            List<String> corners = new ArrayList<>(4);
            for (int corner = 0, rest = i; corner < 4; corner++, rest /= 25) {
                corners.add("[" + points[corner][0] + "," + points[corner][1] + "," + points[corner][2] + ","
                        + (10 + rest % 25) + "," + (900 - 31 * (rest % 25)) + "]");
            }
            groups.add("{\"cell\": [1,0,0], \"faces\": {\"m\": [[" + String.join(",", corners) + "]]}}");
        }
        String text = "{\"format\": \"orthrus:multimesh/1\", \"front\": \"north\","
                + " \"names\": " + NO_NAMES + ","
                + " \"materials\": {\"m\": {\"sprite\": \"@casing\", \"role\": \"plain\"}},"
                + " \"pieces\": {\"p\": {\"cells\": {\"own\": [[0,0,0]], \"slice\": [[1,0,0]]}, \"body\": ["
                + String.join(",", groups) + "], \"moving\": [], \"points\": []}},"
                + " \"sizes\": [{\"count\": [1,1], \"pieces\": [\"p\"]}]}";
        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> assertRefused("budget", text));
    }

    /** Sizes that start alike share what is already put together; each count is still checked as if on its own. */
    @Test
    void sizesThatStartAlikeAreStillCheckedAtEveryCount() {
        String sizes = "[{\"count\": [1,1], \"pieces\": [\"c\",\"r\",\"t\"], \"repeat\": \"r\", \"step\": [0,0,1]},"
                + " {\"count\": [2,2], \"pieces\": [\"c\",\"r\",\"t\"], \"repeat\": \"r\", \"step\": [0,0,1]},"
                + " {\"count\": [3,5], \"pieces\": [\"c\",\"r\",\"t\"], \"repeat\": \"r\", \"step\": [0,0,1]}]";
        // the tail stands one above the copies at every count, so each must be taken up again
        parse(alike("[[0,0,0]]", "[0,0,2]", sizes));
        // the fifth copy, which only the last size lays, falls on a cell of the first piece
        assertRefused("overlap", alike("[[0,0,0],[0,0,5]]", "[0,1,0]", sizes));
    }

    private static String alike(String core, String tail, String sizes) {
        return "{\"format\": \"orthrus:multimesh/1\", \"front\": \"north\","
                + " \"names\": " + NO_NAMES + ", \"materials\": {},"
                + " \"pieces\": {\"c\": {\"cells\": {\"own\": " + core
                + "}, \"body\": [], \"moving\": [], \"points\": []},"
                + " \"r\": " + piece("slice", List.of("[0,0,1]")) + ", \"t\": " + piece("slice", List.of(tail))
                + "}, \"sizes\": " + sizes + "}";
    }

    private static String piece(String kind, List<String> cells) {
        return "{\"cells\": {\"" + kind + "\": [" + String.join(",", cells)
                + "]}, \"body\": [], \"moving\": [], \"points\": []}";
    }

    private static List<String> layer(int from, int z) {
        List<String> cells = new ArrayList<>(4096);
        for (int x = from; x < from + 64; x++) {
            for (int y = 1; y <= 64; y++) cells.add("[" + x + "," + y + "," + z + "]");
        }
        return cells;
    }
}
