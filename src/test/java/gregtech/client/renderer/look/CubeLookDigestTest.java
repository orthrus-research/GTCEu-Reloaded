package gregtech.client.renderer.look;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.Bootstrap;
import gregtech.client.renderer.texture.Textures;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The mesh of every cube renderer's look, pinned: for each renderer GTCEu registers, the quads of its look in all 24
 * states and of its whole cube, and a digest of them, compared exactly with a checked-in listing as the golden lists
 * are (R-189). A change to a look changes its line; the listing is then updated on purpose, after the look is checked
 * in the game.
 */
class CubeLookDigestTest {

    private static final String LISTING = "/gregtech/looks/cube_looks.list";
    private static final Path ACTUAL = Path.of("build", "looks");
    private static final List<String> HEADER = List.of(
            "# The mesh of each cube renderer's look, as <renderer> <look> <quads> <sha-256>, then of each shape look",
            "# (ShapeLooks), as <key> <look> <quads> <sha-256> over its 24 states.",
            "# Each line covers the look in all 24 states (LookState.ALL, emissive faces in the declared layer) and"
                    + " its",
            "# whole cube. CubeLookDigestTest compares this listing exactly; a changed look is updated here on"
                    + " purpose.");

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
        TestMeshes.turnOn();
        Meshes.load(TestMeshes.classpath());
    }

    /** Whether the test classpath holds a texture, as a resource pack would. */
    static boolean hasTexture(String spriteId) {
        int colon = spriteId.indexOf(':');
        String path = "/assets/" + spriteId.substring(0, colon) + "/textures/" + spriteId.substring(colon + 1) + ".png";
        return CubeLookDigestTest.class.getResource(path) != null;
    }

    @Test
    void everyRendererHasALook() {
        List<String> without = new ArrayList<>();
        new TreeMap<>(Textures.CUBE_RENDERER_REGISTRY).forEach((path, renderer) -> {
            if (renderer.look(CubeLookDigestTest::hasTexture) == null) without.add(path);
        });
        assertTrue(without.isEmpty(), () -> "renderers with no look: " + without);
    }

    @Test
    void theLooksMatchTheListing() throws IOException {
        Map<String, String> found = new LinkedHashMap<>();
        List<String> detail = new ArrayList<>();
        new TreeMap<>(Textures.CUBE_RENDERER_REGISTRY).forEach((path, renderer) -> {
            CubeLook look = renderer.look(CubeLookDigestTest::hasTexture);
            if (look == null) return;
            LookDigest digest = new LookDigest();
            for (LookState state : LookState.ALL) {
                LookSink sink = new LookSink(EmissivePolicy.DECLARED);
                look.describe(state, sink);
                LookDigest one = new LookDigest().add(sink.parts());
                detail.add(path + ' ' + state + ' ' + one.quads() + ' ' + one.hex());
                digest.add(sink.parts());
            }
            LookSink cube = new LookSink(EmissivePolicy.DECLARED);
            look.describeCube(cube);
            digest.add(cube.parts());
            found.put(path, look.getClass().getSimpleName() + ' ' + digest.quads() + ' ' + digest.hex());
        });
        ShapeLooks.all().forEach((key, look) -> {
            LookDigest digest = new LookDigest();
            for (LookState state : LookState.ALL) {
                LookSink sink = new LookSink(EmissivePolicy.DECLARED);
                look.describe(state, sink);
                LookDigest one = new LookDigest().add(sink.parts());
                detail.add(key + ' ' + state + ' ' + one.quads() + ' ' + one.hex());
                digest.add(sink.parts());
            }
            found.put(key, look.getClass().getSimpleName() + ' ' + digest.quads() + ' ' + digest.hex());
        });
        assertFalse(found.isEmpty());

        Map<String, String> expected = read();
        if (expected.equals(found)) return;
        List<String> changes = new ArrayList<>();
        expected.forEach((path, line) -> {
            String now = found.get(path);
            if (now == null) changes.add("removed " + path);
            else if (!now.equals(line)) changes.add("changed " + path + ": " + line + " -> " + now);
        });
        found.keySet().stream()
                .filter(path -> !expected.containsKey(path))
                .forEach(path -> changes.add("added " + path));
        if (changes.isEmpty()) changes.add("the same looks in another order");

        Files.createDirectories(ACTUAL);
        List<String> lines = new ArrayList<>(HEADER);
        found.forEach((path, line) -> lines.add(path + ' ' + line));
        Path written = Files.write(ACTUAL.resolve("cube_looks.list"), lines, StandardCharsets.UTF_8);
        Files.write(ACTUAL.resolve("cube_looks_by_state.list"), detail, StandardCharsets.UTF_8);
        StringBuilder message = new StringBuilder("cube_looks.list no longer matches the looks described. ")
                .append("Check the changed looks in the game, then update the listing from ")
                .append(written.toAbsolutePath())
                .append(" (each state's digest is beside it).\n");
        changes.stream()
                .limit(40)
                .forEach(change -> message.append("  ").append(change).append('\n'));
        if (changes.size() > 40)
            message.append("  ... and ").append(changes.size() - 40).append(" more\n");
        fail(message.toString());
    }

    private static Map<String, String> read() throws IOException {
        Map<String, String> expected = new LinkedHashMap<>();
        InputStream stream = CubeLookDigestTest.class.getResourceAsStream(LISTING);
        if (stream == null) return expected;
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank() || line.startsWith("#")) continue;
                int space = line.indexOf(' ');
                expected.put(line.substring(0, space), line.substring(space + 1));
            }
        }
        return expected;
    }
}
