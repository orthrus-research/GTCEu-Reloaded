package gregtech.client.renderer.look;

import static org.junit.jupiter.api.Assertions.*;

import dev.orthlib.api.geometry.Bounds3;
import dev.orthlib.api.mesh.MeshPart;
import gregtech.Bootstrap;
import gregtech.common.pipelike.cable.Insulation;
import gregtech.common.pipelike.fluidpipe.FluidPipeType;
import gregtech.common.pipelike.itempipe.ItemPipeType;
import gregtech.common.pipelike.laser.LaserPipeType;
import gregtech.common.pipelike.optical.OpticalPipeType;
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
import java.util.Set;
import java.util.TreeSet;
import java.util.function.IntConsumer;
import net.minecraft.util.EnumFacing;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The mesh of every pipe look, pinned (step G5's test of the connection masks by thickness and blocked faces): for each
 * pipe look, the faces it draws in each of the 729 states where each side is unconnected, connected, or connected and
 * blocked (the 64 connection masks with every set of blocked faces among them), each state also with every connected
 * side thinner and with every connected side covered, and its emissive faces where it has them, digested and compared
 * exactly with a checked-in listing as the cube looks are.
 */
class PipeLookDigestTest {

    private static final String LISTING = "/gregtech/looks/pipe_looks.list";
    private static final Path ACTUAL = Path.of("build", "looks");
    private static final List<String> HEADER = List.of(
            "# The mesh of each pipe look (PipeLooks), as <key> <thickness> <quads> <sha-256>: the faces it draws in",
            "# each of the 729 states of unconnected, connected and blocked sides, each also with every connected side",
            "# thinner and with every connected side covered, and its emissive faces where it has them; faces of no",
            "# area are left out. PipeLookDigestTest compares this listing exactly; a changed look is updated here on",
            "# purpose.");

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
    }

    /** The connection bits and blocked faces of each tested state: {connections, blocked}. */
    static List<int[]> states() {
        List<int[]> states = new ArrayList<>();
        for (int state = 0; state < 729; state++) {
            int connected = 0, blocked = 0;
            int rest = state;
            for (int side = 0; side < 6; side++) {
                int choice = rest % 3;
                rest /= 3;
                if (choice >= 1) connected |= 1 << side;
                if (choice == 2) blocked |= 1 << side;
            }
            states.add(new int[] {connected, blocked});
            if (connected != 0) {
                states.add(new int[] {connected | connected << 6, blocked});
                states.add(new int[] {connected | connected << 12, blocked});
            }
        }
        return states;
    }

    @Test
    void everyFaceDrawnHasAPart() {
        PipeLooks.all().forEach((key, look) -> {
            Map<Integer, List<MeshPart>> parts = PipeParts.parts(look, true);
            IntConsumer check = code -> assertEquals(
                    hasArea(code, look.thickness()),
                    parts.containsKey(code),
                    () -> key + " has a part for face " + Integer.toHexString(code) + " only if the face has area");
            for (int[] state : states()) {
                PipeFaces.faces(state[0], state[1], check);
                if (look.emissive() != null) PipeFaces.emissiveFaces(state[0], check);
            }
        });
    }

    /** Whether a face has area: all but the four sides of a full-width pipe's arms, which have no length. */
    private static boolean hasArea(int code, float thickness) {
        int box = PipeFaces.box(code);
        if (thickness < 1 || box == PipeFaces.CORE) return true;
        return PipeFaces.side(code).getAxis() == EnumFacing.VALUES[(box - 1) % 6].getAxis();
    }

    @Test
    void aFullWidthPipeDrawsItsEndsWhereTheDrawingDoes() {
        // the end of a full-width arm lies on the block's side; standing off a cover, a thousandth within it
        Bounds3 end = PipeParts.faceBounds(PipeFaces.arm(EnumFacing.WEST), EnumFacing.WEST, 1.0f);
        assertNotNull(end);
        assertEquals(0, end.minimum().x());
        Bounds3 covered = PipeParts.faceBounds(PipeFaces.coverArm(EnumFacing.EAST), EnumFacing.EAST, 1.0f);
        assertNotNull(covered);
        assertEquals(0.999, covered.maximum().x());
        assertEquals(0, covered.minimum().y());
        assertEquals(1, covered.maximum().z());
        assertNull(PipeParts.faceBounds(PipeFaces.arm(EnumFacing.WEST), EnumFacing.UP, 1.0f));
    }

    /** Every thickness a pipe type has is described and pinned, so the masks are tested at each one. */
    @Test
    void everyPipeThicknessHasALook() {
        Set<Float> types = new TreeSet<>();
        for (FluidPipeType type : FluidPipeType.VALUES) types.add(type.getThickness());
        for (ItemPipeType type : ItemPipeType.VALUES) types.add(type.getThickness());
        for (Insulation type : Insulation.VALUES) types.add(type.getThickness());
        for (OpticalPipeType type : OpticalPipeType.values()) types.add(type.getThickness());
        for (LaserPipeType type : LaserPipeType.values()) types.add(type.getThickness());
        Set<Float> looks = new TreeSet<>();
        PipeLooks.all().values().forEach(look -> looks.add(look.thickness()));
        assertEquals(types, looks);
        assertEquals(8, looks.size(), "0.125, 0.25, 0.375, 0.5, 0.75, 0.875, 0.95 and 1.0");
    }

    @Test
    void theFacesFollowTheConnections() {
        List<Integer> faces = new ArrayList<>();
        PipeFaces.faces(0, 0, faces::add);
        assertEquals(6, faces.size());
        faces.forEach(code -> assertEquals(PipeFaces.ISOLATED, PipeFaces.kind(code)));

        // a straight pipe north to south: open core faces would hide inside it, so the core shows its four sides
        faces.clear();
        int straight = 1 << EnumFacing.NORTH.getIndex() | 1 << EnumFacing.SOUTH.getIndex();
        PipeFaces.faces(straight, 0, faces::add);
        long open =
                faces.stream().filter(c -> PipeFaces.kind(c) == PipeFaces.OPEN).count();
        long sides =
                faces.stream().filter(c -> PipeFaces.kind(c) == PipeFaces.SIDE).count();
        assertEquals(2, open);
        assertEquals(4 + 8, sides);

        // one connection: the face opposite it is open
        faces.clear();
        PipeFaces.faces(1 << EnumFacing.NORTH.getIndex(), 0, faces::add);
        assertTrue(faces.contains(PipeFaces.code(PipeFaces.OPEN, PipeFaces.CORE, EnumFacing.SOUTH, 0)));

        // a blocked arm: its four sides carry the blocked overlay, and the core's sides that border it a restrictor
        faces.clear();
        int north = 1 << EnumFacing.NORTH.getIndex();
        PipeFaces.faces(north | 1 << EnumFacing.EAST.getIndex(), north, faces::add);
        assertEquals(
                4,
                faces.stream()
                        .filter(c -> PipeFaces.kind(c) == PipeFaces.BLOCKED)
                        .count());
        assertTrue(faces.contains(PipeFaces.code(PipeFaces.RESTRICT, PipeFaces.CORE, EnumFacing.UP, 1)));

        // a covered arm's open end stands off the cover
        faces.clear();
        PipeFaces.faces(north | north << 12, 0, faces::add);
        assertTrue(faces.contains(
                PipeFaces.code(PipeFaces.OPEN, PipeFaces.coverArm(EnumFacing.NORTH), EnumFacing.NORTH, 0)));
    }

    @Test
    void theLooksMatchTheListing() throws IOException {
        Map<String, String> found = new LinkedHashMap<>();
        List<int[]> states = states();
        PipeLooks.all().forEach((key, look) -> {
            Map<Integer, List<MeshPart>> parts = PipeParts.parts(look, true);
            LookDigest digest = new LookDigest();
            IntConsumer add = code -> {
                List<MeshPart> part = parts.get(code);
                if (part != null) digest.add(part);
            };
            for (int[] state : states) {
                PipeFaces.faces(state[0], state[1], add);
                if (look.emissive() != null) PipeFaces.emissiveFaces(state[0], add);
            }
            found.put(key, look.thickness() + " " + digest.quads() + ' ' + digest.hex());
        });
        assertFalse(found.isEmpty());

        Map<String, String> expected = read();
        if (expected.equals(found)) return;
        List<String> changes = new ArrayList<>();
        expected.forEach((key, line) -> {
            String now = found.get(key);
            if (now == null) changes.add("removed " + key);
            else if (!now.equals(line)) changes.add("changed " + key + ": " + line + " -> " + now);
        });
        found.keySet().stream().filter(key -> !expected.containsKey(key)).forEach(key -> changes.add("added " + key));
        if (changes.isEmpty()) changes.add("the same looks in another order");
        Files.createDirectories(ACTUAL);
        List<String> lines = new ArrayList<>(HEADER);
        found.forEach((key, line) -> lines.add(key + ' ' + line));
        Path written = Files.write(ACTUAL.resolve("pipe_looks.list"), lines, StandardCharsets.UTF_8);
        StringBuilder message = new StringBuilder("pipe_looks.list no longer matches the pipe looks described. ")
                .append("Check the changed looks in the game, then update the listing from ")
                .append(written.toAbsolutePath())
                .append(".\n");
        changes.stream()
                .limit(40)
                .forEach(change -> message.append("  ").append(change).append('\n'));
        fail(message.toString());
    }

    private static Map<String, String> read() throws IOException {
        Map<String, String> expected = new LinkedHashMap<>();
        InputStream stream = PipeLookDigestTest.class.getResourceAsStream(LISTING);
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
