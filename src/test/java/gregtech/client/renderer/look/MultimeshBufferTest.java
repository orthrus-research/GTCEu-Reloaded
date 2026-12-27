package gregtech.client.renderer.look;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.client.renderer.look.MultimeshRenderer.Mesh;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.Random;
import java.util.Set;
import net.minecraftforge.client.model.pipeline.LightUtil;
import org.junit.jupiter.api.Test;

/** Which parts go to graphics memory, and what of them. */
class MultimeshBufferTest {

    private static final int LARGE = MultimeshBuffer.LARGE_MACHINE;

    static Mesh mesh(int pass, int quads, MultimeshCondition.State... states) {
        return new Mesh(
                pass,
                new int[quads * 4 * MultimeshRenderer.STRIDE],
                new float[quads * 3],
                new boolean[quads],
                new boolean[quads],
                states.length == 0 ? null : Set.of(states));
    }

    @Test
    void aMachineOfSmallPartsHasNone() {
        Mesh[][] meshes = new Mesh[100][];
        for (int i = 0; i < meshes.length; i++) meshes[i] = new Mesh[] {mesh(0, MultimeshBuffer.LARGE_PART - 1)};
        assertNull(MultimeshBuffer.of(meshes));
        assertNull(MultimeshBuffer.of(new Mesh[][] {{mesh(0, LARGE - 1)}}), "one part below the machine's line");
        assertNull(MultimeshBuffer.of(new Mesh[][] {}));
    }

    @Test
    void aPartGoesOneWayWithAllItsFaces() {
        assertNull(MultimeshBuffer.of(new Mesh[][] {{mesh(1, 1000)}}));
        assertNull(MultimeshBuffer.of(new Mesh[][] {{mesh(1, 1), mesh(0, LARGE)}}), "a translucent face on it");
        MultimeshBuffer buffer = MultimeshBuffer.of(new Mesh[][] {
            {mesh(0, LARGE), mesh(1, 1)}, {mesh(0, 1), mesh(0, LARGE), mesh(0, 2)}, {mesh(0, 1)}
        });
        assertArrayEquals(new int[] {-1, -1}, buffer.first[0]);
        assertArrayEquals(new int[] {0, 4, (LARGE + 1) * 4}, buffer.first[1]);
        assertArrayEquals(new int[] {-1}, buffer.first[2], "a small part");
        assertEquals((LARGE + 3) * 4 * MultimeshBuffer.STRIDE, buffer.bytes());
    }

    @Test
    void onlyFacesOfTheSameStateCountTogether() {
        Mesh active = mesh(0, LARGE / 2, MultimeshCondition.State.ACTIVE);
        Mesh idle = mesh(0, LARGE / 2, MultimeshCondition.State.IDLE);
        assertNull(MultimeshBuffer.of(new Mesh[][] {{active, idle}}));
        assertNotNull(MultimeshBuffer.of(new Mesh[][] {{active, idle, mesh(0, LARGE / 2)}}));
    }

    @Test
    void copiesOfAPartAreCountedEachAndKeptOnce() {
        Mesh[] copied = {mesh(0, LARGE / 2), mesh(0, 1)};
        Mesh[] other = {mesh(0, LARGE)};
        MultimeshBuffer buffer = MultimeshBuffer.of(new Mesh[][] {copied, copied, other});
        assertArrayEquals(new int[] {0, LARGE / 2 * 4}, buffer.first[0]);
        assertArrayEquals(new int[] {0, LARGE / 2 * 4}, buffer.first[1]);
        assertArrayEquals(new int[] {(LARGE / 2 + 1) * 4}, buffer.first[2]);

        ByteBuffer written = ByteBuffer.allocate(buffer.bytes());
        buffer.write(written);
        assertEquals(0, written.remaining(), "each mesh once");
        assertNotNull(MultimeshBuffer.of(new Mesh[][] {copied, copied}), "two halves reach the line");
        assertNull(MultimeshBuffer.of(new Mesh[][] {copied}));
    }

    @Test
    void aVertexKeepsWhatTheShaderNeeds() {
        Mesh mesh = mesh(0, LARGE);
        int second = MultimeshRenderer.STRIDE * 5;
        mesh.data()[second] = Float.floatToRawIntBits(1.5F);
        mesh.data()[second + 3] = 0x80FF0102;
        mesh.data()[second + 4] = Float.floatToRawIntBits(0.25F);
        mesh.data()[second + 6] = 0xF0 | 0xA0 << 16;
        mesh.normals()[1] = 1;
        mesh.normals()[4] = 1;
        mesh.diffuse()[1] = true;
        mesh.painted()[1] = true;

        MultimeshBuffer buffer = MultimeshBuffer.of(new Mesh[][] {{mesh}});
        ByteBuffer written = ByteBuffer.allocate(buffer.bytes()).order(ByteOrder.LITTLE_ENDIAN);
        buffer.write(written);
        int at = 5 * MultimeshBuffer.STRIDE;
        assertEquals(1.5F, written.getFloat(at));
        assertEquals(0x80FF0102, written.getInt(at + 12), "red, green, blue, alpha, low first");
        assertEquals(0.25F, written.getFloat(at + 16));
        assertEquals(0xF0, written.getFloat(at + 24), "block light");
        assertEquals(0xA0, written.getFloat(at + 28), "sky light");
        assertEquals(1, written.getFloat(at + 36));
        assertEquals(1, written.getFloat(at + 44), "takes the paint");
        assertEquals(0, written.getFloat(36), "the first quad has a normal but is not shaded");
        assertEquals(0, written.getFloat(44));
    }

    @Test
    void theShadersValuesPlaceAPointAsTheMatrixDoes() {
        Random random = new Random(7);
        double[] m = random.doubles(12, -2, 2).toArray(),
                n = random.doubles(9, -1, 1).toArray();
        FloatBuffer values = FloatBuffer.allocate(32);
        MultimeshBuffer.values(values, m, n, 3, -2, 5, 10.5, -20, 30, 0x00F000A0, 0x336699);

        double[] origin = {10.5, -20, 30};
        for (int row = 0; row < 3; row++) {
            double expected = m[row * 4] * (0.25 + 3)
                    + m[row * 4 + 1] * (0.5 - 2)
                    + m[row * 4 + 2] * (0.75 + 5)
                    + m[row * 4 + 3]
                    + origin[row];
            double placed = values.get(row * 4) * 0.25
                    + values.get(row * 4 + 1) * 0.5
                    + values.get(row * 4 + 2) * 0.75
                    + values.get(row * 4 + 3);
            assertEquals(expected, placed, 1e-4);
            for (int k = 0; k < 3; k++) assertEquals((float) n[row * 3 + k], values.get(12 + row * 4 + k));
        }
        assertEquals(0x33 / 255F, values.get(24));
        assertEquals(0x66 / 255F, values.get(25));
        assertEquals(0x99 / 255F, values.get(26));
        assertEquals(0xA0, values.get(28), "block light");
        assertEquals(0xF0, values.get(29), "sky light");
    }

    @Test
    void theShaderShadesASideAsTheGameDoes() {
        TestCard.Shade shader = TestCard.Shade.read();
        for (float[] n :
                new float[][] {{1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0.6F, 0, 0.8F}, {0, 0.6F, -0.8F}}) {
            assertEquals(LightUtil.diffuseLight(n[0], n[1], n[2]), shader.of(n[0], n[1], n[2]), 1e-6);
        }
    }

    @Test
    void theShaderCountsFogAsTheGameDoes() throws IOException {
        assertTrue(MultimeshCard.source(true).startsWith("#version 120\n#define RADIAL_FOG\n"));
        assertFalse(MultimeshCard.source(false).contains("#define"));
    }
}
