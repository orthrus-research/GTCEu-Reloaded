package gregtech.client.renderer.look;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A graphics card without one: it keeps what it is given and moves and shades it by the arithmetic of the shader. */
final class TestCard implements MultimeshCard {

    static final int PROGRAM = 7;

    /** The program in use. */
    int program;

    boolean links = true, holds = true, breaks;
    int linked, unlinked, filled, begun;
    /** The vertices held, by the name of their vertex array. */
    final Map<Integer, float[][]> held = new HashMap<>();

    final List<Vertex> drawn = new ArrayList<>();
    private final Shade shade = Shade.read();
    private int array;

    /** A vertex as it leaves the shader, its colour as the block format has it. */
    record Vertex(float x, float y, float z, int colour, float u, float v, int light) {}

    @Override
    public int program() {
        return program;
    }

    @Override
    public int link() {
        linked++;
        return links ? PROGRAM : -1;
    }

    @Override
    public int[] fill(ByteBuffer vertices) {
        filled++;
        if (!holds) return null;
        float[][] all = new float[vertices.remaining() / MultimeshBuffer.STRIDE][];
        for (int i = 0; i < all.length; i++) {
            int at = i * MultimeshBuffer.STRIDE;
            float[] one = new float[15];
            for (int k = 0; k < 3; k++) one[k] = vertices.getFloat(at + k * 4);
            for (int k = 0; k < 4; k++) one[3 + k] = vertices.get(at + 12 + k) & 0xFF;
            for (int k = 0; k < 8; k++) one[7 + k] = vertices.getFloat(at + 16 + k * 4);
            all[i] = one;
        }
        held.put(filled, all);
        return new int[] {filled, filled};
    }

    @Override
    public void delete(int array, int buffer) {
        if (held.remove(array) == null) throw new IllegalStateException("not held");
    }

    @Override
    public void unlink(int program) {
        if (program != PROGRAM || unlinked++ > 0) throw new IllegalStateException("not linked");
    }

    @Override
    public void begin(int program, int array) {
        if (this.program != 0) throw new IllegalStateException("another program is in use");
        this.program = program;
        this.array = array;
        begun++;
    }

    @Override
    public void end() {
        if (program != PROGRAM) throw new IllegalStateException("not begun");
        program = 0;
    }

    @Override
    public void draw(FloatBuffer part, int first, int vertices) {
        if (program != PROGRAM) throw new IllegalStateException("not begun");
        if (breaks) throw new IllegalStateException("broken");
        for (int i = first; i < first + vertices; i++) drawn.add(vertex(part, held.get(array)[i]));
    }

    private Vertex vertex(FloatBuffer part, float[] in) {
        float[] placed = new float[3], turned = new float[3];
        for (int row = 0; row < 3; row++) {
            for (int k = 0; k < 3; k++) {
                placed[row] += part.get(row * 4 + k) * in[k];
                turned[row] += part.get(12 + row * 4 + k) * in[11 + k];
            }
            placed[row] += part.get(row * 4 + 3);
        }
        float size = (float) Math.sqrt(turned[0] * turned[0] + turned[1] * turned[1] + turned[2] * turned[2]);
        float shaded = size > 0 ? shade.of(turned[0] / size, turned[1] / size, turned[2] / size) : 1;
        int colour = (int) in[6] << 24;
        for (int k = 0; k < 3; k++) {
            float paint = 1 + (part.get(24 + k) - 1) * in[14];
            colour |= (int) (in[3 + k] * shaded * paint + 0.002F) << k * 8;
        }
        int light = (int) Math.max(in[9], part.get(28)) | (int) Math.max(in[10], part.get(29)) << 16;
        return new Vertex(placed[0], placed[1], placed[2], colour, in[7], in[8], light);
    }

    /** The shade of a side, with the numbers that stand in the shader's file. */
    record Shade(float x, float up, float parts, float z, float most) {

        private static final String NUMBER = "(\\d+\\.\\d+)";
        private static final Pattern LINE = Pattern.compile("shade = min\\(square\\.x \\* " + NUMBER
                + " \\+ square\\.y \\* \\(" + NUMBER + " \\+ turned\\.y\\) / " + NUMBER + " \\+ square\\.z \\* "
                + NUMBER
                + ", " + NUMBER + "\\);");

        static Shade read() {
            try {
                Matcher line = LINE.matcher(MultimeshCard.source(false));
                if (!line.find()) throw new IllegalStateException("the shader shades in another way than this test");
                float[] n = new float[5];
                for (int i = 0; i < n.length; i++) n[i] = Float.parseFloat(line.group(i + 1));
                return new Shade(n[0], n[1], n[2], n[3], n[4]);
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
        }

        float of(float nx, float ny, float nz) {
            return Math.min(nx * nx * x + ny * ny * (up + ny) / parts + nz * nz * z, most);
        }
    }
}
