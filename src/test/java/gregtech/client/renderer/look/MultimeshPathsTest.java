package gregtech.client.renderer.look;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.Bootstrap;
import gregtech.GameStateExtension;
import gregtech.api.metatileentity.multiblock.MultimeshState;
import gregtech.api.metatileentity.multiblock.TestMultiblock;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.opengl.GL11;

/** Which way the parts of a machine are drawn, and that both ways draw the same. */
@ExtendWith(GameStateExtension.class)
class MultimeshPathsTest {

    /** Faces that make a part large, and a machine too. */
    private static final int MANY = MultimeshBuffer.LARGE_MACHINE;

    private static final int FEW = 5;

    private static final String TURN = "{\"kind\":\"turn\",\"pivot\":[300,200,100],\"axis\":[1024,512,256],"
            + "\"driver\":{\"kind\":\"clock\",\"period\":37,\"in\":[\"idle\",\"active\",\"paused\"]}}";

    private static final String[] FACES = {
        "[[0,0,0,0,1024],[0,1024,0,0,0],[1024,1024,0,1024,0],[1024,0,0,1024,1024]]",
        "[[0,512,0,0,1024],[0,512,1024,0,0],[1024,512,1024,1024,0],[1024,512,0,1024,1024]]",
        "[[0,0,0,0,1024],[0,0,1024,0,0],[0,1024,1024,1024,0],[0,1024,0,1024,1024]]",
        "[[0,0,0,0,1024],[0,1024,1024,0,0],[1024,1024,1024,1024,0],[1024,0,0,1024,1024]]"
    };

    /** The role of each material, and what else it has. */
    private static final Map<String, String> MATERIALS = Map.of(
            "solid", "\"plain\",\"tint\":\"#c08040\"",
            "paint", "\"paint\",\"layer\":\"cutout\"",
            "glow", "\"glow\"",
            "clear", "\"plain\",\"layer\":\"translucent\"");

    private TestCard card;

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
        TestMeshes.turnOn();
        Meshes.load(TestMeshes.classpath());
    }

    @BeforeEach
    void insert() {
        card = new TestCard();
        MultimeshBuffer.use(card);
    }

    @AfterEach
    void remove() {
        MultimeshBuffer.use(MultimeshCard.GAME);
    }

    /** Faces of a material, the first of them in the same places whatever the material. */
    private static String faces(String material, int count) {
        List<String> faces = new ArrayList<>();
        for (int i = 0; i < count; i++) faces.add(FACES[i % FACES.length]);
        return "{\"faces\":{\"" + material + "\":[" + String.join(",", faces) + "]}}";
    }

    private static String in(String state, String faces) {
        return "{\"when\":{\"state\":[\"" + state + "\"]}," + faces.substring(1);
    }

    private static String part(String... groups) {
        return "\"light\":[0,1,0],\"motion\":" + TURN + ",\"groups\":[" + String.join(",", groups) + "]}";
    }

    private static MultimeshFile model(String... parts) {
        List<String> moving = new ArrayList<>();
        for (String part : parts) moving.add("{\"name\":\"a" + moving.size() + "\"," + part);
        List<String> materials = new ArrayList<>();
        MATERIALS.forEach((name, rest) -> {
            if (String.join("", parts).contains("\"" + name + "\":[[")) {
                materials.add("\"" + name + "\":{\"sprite\":\"gregtech:blocks/own\",\"role\":" + rest + "}");
            }
        });
        String text = "{\"format\":\"orthrus:multimesh/1\",\"front\":\"north\","
                + "\"names\":{\"values\":[],\"places\":[],\"classes\":[],\"tanks\":[],\"points\":[]},\"materials\":{"
                + String.join(",", materials) + "},"
                + "\"pieces\":{\"p\":{\"cells\":{\"own\":[[0,0,0]]},\"body\":[],\"moving\":["
                + String.join(",", moving) + "],\"points\":[]}},\"sizes\":[{\"count\":[1,1],\"pieces\":[\"p\"]}]}";
        return MultimeshReader.parse(text.getBytes(StandardCharsets.UTF_8));
    }

    private static MultimeshRenderer renderer(TestMultiblock machine, MultimeshFile model) {
        return renderer(machine, model, EnumFacing.NORTH, EnumFacing.NORTH, false);
    }

    private static MultimeshRenderer renderer(
            TestMultiblock machine, MultimeshFile model, EnumFacing front, EnumFacing upwards, boolean flipped) {
        MultimeshRenderer renderer = new MultimeshRenderer(
                machine,
                new MultimeshRendererTest.Client(
                        new MultimeshHold(
                                machine.getPos(),
                                front,
                                upwards,
                                flipped,
                                new ResourceLocation("gregtech", "multimesh/paths"),
                                1,
                                Map.of()),
                        model));
        for (int i = 0; i < 5; i++) renderer.tick();
        return renderer;
    }

    /** @return what one pass puts in the shared buffer; the rest is with the card */
    private static List<TestCard.Vertex> shared(MultimeshRenderer renderer, int pass, boolean direct) {
        BufferBuilder buffer = new BufferBuilder(4096);
        buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.BLOCK);
        renderer.render(buffer, 10.25, -3.5, 7.75, 0.3F, pass, direct);
        buffer.finishDrawing();
        ByteBuffer bytes = buffer.getByteBuffer();
        List<TestCard.Vertex> vertices = new ArrayList<>();
        for (int i = 0; i < buffer.getVertexCount(); i++) {
            int at = i * DefaultVertexFormats.BLOCK.getSize();
            vertices.add(new TestCard.Vertex(
                    bytes.getFloat(at),
                    bytes.getFloat(at + 4),
                    bytes.getFloat(at + 8),
                    bytes.getInt(at + 12),
                    bytes.getFloat(at + 16),
                    bytes.getFloat(at + 20),
                    bytes.getInt(at + 24)));
        }
        return vertices;
    }

    private static void assertSame(List<TestCard.Vertex> expected, List<TestCard.Vertex> vertices, String what) {
        assertEquals(expected.size(), vertices.size(), what);
        for (int i = 0; i < expected.size(); i++) {
            TestCard.Vertex one = expected.get(i), other = vertices.get(i);
            assertEquals(one.x(), other.x(), 1e-5, what);
            assertEquals(one.y(), other.y(), 1e-5, what);
            assertEquals(one.z(), other.z(), 1e-5, what);
            assertEquals(one.u(), other.u(), what);
            assertEquals(one.v(), other.v(), what);
            assertEquals(one.light(), other.light(), what);
            for (int shift = 0; shift < 32; shift += 8) {
                assertEquals(one.colour() >>> shift & 0xFF, other.colour() >>> shift & 0xFF, 1, what);
            }
        }
    }

    @Test
    void theFacesOfAPartGoOneWayTogether(@TempDir Path directory) {
        TestMultiblock machine = MultimeshRendererTest.machine(directory);
        MultimeshRenderer opaque =
                renderer(machine, model(part(faces("solid", MANY), faces("glow", FEW), faces("paint", FEW))));
        assertEquals(List.of(), shared(opaque, 0, true), "the few that lie on the many go with them");
        assertEquals((MANY + 2 * FEW) * 4, card.drawn.size());
        for (int layer = 0; layer < 2; layer++) {
            for (int v = 0; v < FEW * 4; v++) {
                TestCard.Vertex below = card.drawn.get(v), above = card.drawn.get((MANY + layer * FEW) * 4 + v);
                assertEquals(
                        List.of(below.x(), below.y(), below.z()),
                        List.of(above.x(), above.y(), above.z()),
                        "in exactly the same place");
            }
        }

        card.drawn.clear();
        MultimeshRenderer translucent =
                renderer(machine, model(part(faces("solid", MANY), faces("glow", MANY), faces("clear", FEW))));
        List<TestCard.Vertex> below = shared(translucent, 0, true), above = shared(translucent, 1, true);
        assertEquals(List.of(), card.drawn, "one translucent face keeps the whole part in the shared buffer");
        assertEquals(2 * MANY * 4, below.size());
        assertEquals(FEW * 4, above.size());
        for (int v = 0; v < above.size(); v++) {
            assertEquals(below.get(v).x(), above.get(v).x());
            assertEquals(below.get(v).y(), above.get(v).y());
            assertEquals(below.get(v).z(), above.get(v).z());
        }
    }

    @Test
    void aMachineMayUseBothWays(@TempDir Path directory) {
        TestMultiblock machine = MultimeshRendererTest.machine(directory);
        machine.setPaintingColor(0x336699);
        MultimeshRenderer renderer = renderer(
                machine,
                model(
                        part(faces("solid", FEW)),
                        part(faces("paint", MANY), faces("glow", FEW)),
                        part(faces("solid", MANY), faces("clear", FEW))));
        List<TestCard.Vertex> all = shared(renderer, 0, false);
        assertEquals(0, card.begun, "drawn where parts may not be drawn at once");
        List<TestCard.Vertex> rest = shared(renderer, 0, true);
        int small = FEW * 4, large = (MANY + FEW) * 4;
        assertSame(all.subList(small, small + large), card.drawn, "the large part");
        List<TestCard.Vertex> others = new ArrayList<>(all.subList(0, small));
        others.addAll(all.subList(small + large, all.size()));
        assertEquals(others, rest, "the small part and the one with a translucent face");
        shared(renderer, 1, true);
        assertEquals(1, card.begun, "nothing for the card in the translucent pass");
    }

    @Test
    void aTurnedOrMirroredMachineIsTheSameBothWays(@TempDir Path directory) {
        TestMultiblock machine = MultimeshRendererTest.machine(directory);
        machine.setPaintingColor(0x80C020);
        MultimeshFile model = model(part(faces("paint", MANY), faces("solid", MANY), faces("glow", FEW)));
        for (EnumFacing front : EnumFacing.VALUES) {
            for (EnumFacing upwards : EnumFacing.HORIZONTALS) {
                for (boolean flipped : new boolean[] {false, true}) {
                    card.drawn.clear();
                    MultimeshRenderer renderer = renderer(machine, model, front, upwards, flipped);
                    assertEquals(List.of(), shared(renderer, 0, true));
                    assertSame(shared(renderer, 0, false), card.drawn, front + " " + upwards + " " + flipped);
                }
            }
        }
    }

    @Test
    void facesOfAStateAreDrawnAndCountedInThatState(@TempDir Path directory) {
        TestMultiblock machine = MultimeshRendererTest.machine(directory);
        MultimeshRendererTest.show(machine, MultimeshState.IDLE, false, 1);
        MultimeshRenderer renderer = renderer(
                machine,
                model(part(
                        faces("solid", MANY / 2), in("active", faces("glow", MANY)), in("paused", faces("glow", 1)))));
        assertEquals(MANY / 2 * 4, shared(renderer, 0, true).size(), "too few are shown");
        assertEquals(0, card.filled + card.begun, "and the card is not asked");

        MultimeshRendererTest.show(machine, MultimeshState.ACTIVE, false, 2);
        renderer.tick();
        assertEquals(List.of(), shared(renderer, 0, true));
        assertSame(shared(renderer, 0, false), card.drawn, "active");
        assertEquals((MANY / 2 + MANY) * 4, card.drawn.size());

        MultimeshRendererTest.show(machine, MultimeshState.ACTIVE, true, 3);
        renderer.tick();
        assertEquals((MANY / 2 + 1) * 4, shared(renderer, 0, true).size(), "paused");
        assertEquals(1, card.begun);
    }

    @Test
    void theProgramInUseIsAskedForEveryMachine(@TempDir Path directory) {
        TestMultiblock machine = MultimeshRendererTest.machine(directory);
        MultimeshRenderer renderer = renderer(machine, model(part(faces("solid", MANY))));
        assertEquals(0, shared(renderer, 0, true).size());
        // in the same frame, with no tick between
        card.program = 42;
        assertEquals(MANY * 4, shared(renderer, 0, true).size(), "another renderer's program");
        assertEquals(42, card.program, "stays in use");
        card.program = 0;
        assertEquals(0, shared(renderer, 0, true).size());
        assertEquals(0, card.program);
        assertEquals(2, card.begun);
    }

    @Test
    void aThrowWhileDrawingPutsTheProgramBack(@TempDir Path directory) {
        TestMultiblock machine = MultimeshRendererTest.machine(directory);
        MultimeshRenderer renderer = renderer(machine, model(part(faces("solid", MANY))));
        card.breaks = true;
        assertThrows(IllegalStateException.class, () -> shared(renderer, 0, true));
        assertEquals(0, card.program);
        card.breaks = false;
        assertEquals(0, shared(renderer, 0, true).size(), "the next frame draws");
        assertEquals(MANY * 4, card.drawn.size());
    }

    @Test
    void memoryGoesBackWithTheMachineAndIsFilledAgain(@TempDir Path directory) {
        TestMultiblock machine = MultimeshRendererTest.machine(directory);
        MultimeshRenderer renderer = renderer(machine, model(part(faces("solid", MANY))));
        assertEquals(0, card.filled, "not before it is drawn");
        shared(renderer, 0, true);
        shared(renderer, 0, true);
        assertEquals(1, card.filled);
        for (int i = 0; i < MultimeshBuffer.UNSEEN; i++) MultimeshBuffer.tick();
        assertEquals(1, card.held.size());
        MultimeshBuffer.tick();
        assertEquals(0, card.held.size(), "nobody has seen it for long");
        assertEquals(0, shared(renderer, 0, true).size());
        assertEquals(2, card.filled);
        assertEquals(1, card.held.size());

        MultimeshBuffer alone =
                MultimeshBuffer.of(new MultimeshRenderer.Mesh[][] {{MultimeshBufferTest.mesh(0, MANY)}});
        alone.free();
        assertTrue(alone.begin(MultimeshCondition.State.IDLE));
        alone.end();
        assertEquals(2, card.held.size());
        alone.free();
        alone.free();
        assertEquals(1, card.held.size());
    }

    @Test
    void aCardThatCannotIsAskedOnce(@TempDir Path directory) {
        TestMultiblock machine = MultimeshRendererTest.machine(directory);
        MultimeshRenderer renderer = renderer(machine, model(part(faces("solid", MANY))));
        card.links = false;
        for (int i = 0; i < 3; i++)
            assertEquals(MANY * 4, shared(renderer, 0, true).size(), "no program");
        assertEquals(1, card.linked);
        assertEquals(0, card.filled);
        assertEquals(0, card.unlinked, "there is none to delete");

        card = new TestCard();
        card.holds = false;
        MultimeshBuffer.use(card);
        for (int i = 0; i < 3; i++)
            assertEquals(MANY * 4, shared(renderer, 0, true).size(), "no memory");
        assertEquals(1, card.filled);
        assertEquals(1, card.unlinked, "the program goes with the path");
        assertEquals(0, card.begun);
    }
}
