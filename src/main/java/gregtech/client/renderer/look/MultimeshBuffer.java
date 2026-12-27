package gregtech.client.renderer.look;

import gregtech.client.renderer.look.MultimeshRenderer.Mesh;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.BufferUtils;
import org.lwjgl.system.MemoryUtil;

/**
 * The large opaque parts of one machine in graphics memory, where the graphics card moves and shades them. The rest of
 * the machine goes through the shared block buffer: small parts, for which that is cheaper, and those with a translucent
 * face, which has to be sorted with everything else there. A part goes one way with all its faces, since faces that lie
 * on each other come to the same depth only when the same arithmetic places them. Client thread.
 */
@SideOnly(Side.CLIENT)
final class MultimeshBuffer {

    /** The fewest quads that are worth a draw call of their own; a part needs one mesh of that many. */
    static final int LARGE_PART = 32;
    /**
     * The fewest quads of large parts that are worth the change of the graphics state, counting every copy and only what
     * the machine's state shows.
     */
    static final int LARGE_MACHINE = 128;
    /** The ticks after which the memory of a machine nobody has seen is given back; it is filled again when needed. */
    static final int UNSEEN = 1200;

    /** Position, colour, place on the sprite with light, normal with paint. */
    static final int STRIDE = 48;
    /** The uniform's vectors, each of four numbers. */
    private static final int UNIFORM = 8 * 4;

    private static final Set<MultimeshBuffer> FILLED = new HashSet<>();
    private static final FloatBuffer VALUES = BufferUtils.createFloatBuffer(UNIFORM);

    private static MultimeshCard card = MultimeshCard.GAME;
    private static int now;
    /** 0 before the first use, negative where the graphics card or its driver cannot do it. */
    private static int program;

    /** For each part and mesh its first vertex, or -1 for the meshes of a part that is not here. */
    final int[][] first;

    private final Mesh[][] meshes;
    private final int vertices;
    /** The quads there are to draw in each state. */
    private final int[] shown;

    private int array, buffer;
    private int seen;

    private MultimeshBuffer(Mesh[][] meshes, int[][] first, int vertices, int[] shown) {
        this.meshes = meshes;
        this.first = first;
        this.vertices = vertices;
        this.shown = shown;
    }

    /** @return what of a machine's parts is large, holding no memory yet, or {@code null} where too little is */
    static @Nullable MultimeshBuffer of(Mesh[][] meshes) {
        int[][] first = new int[meshes.length][];
        Map<Mesh[], int[]> known = new IdentityHashMap<>();
        MultimeshCondition.State[] states = MultimeshCondition.State.values();
        int[] shown = new int[states.length];
        int vertices = 0;
        for (int i = 0; i < meshes.length; i++) {
            boolean large = large(meshes[i]);
            // the copies of a part share their meshes
            int[] starts = known.get(meshes[i]);
            if (starts == null) {
                starts = new int[meshes[i].length];
                for (int k = 0; k < starts.length; k++) {
                    starts[k] = large ? vertices : -1;
                    if (large) vertices += meshes[i][k].painted().length * 4;
                }
                known.put(meshes[i], starts);
            }
            first[i] = starts;
            if (!large) continue;
            for (Mesh mesh : meshes[i]) {
                for (MultimeshCondition.State state : states) {
                    if (mesh.shows(state)) shown[state.ordinal()] += mesh.painted().length;
                }
            }
        }
        for (int quads : shown) {
            if (quads >= LARGE_MACHINE) return new MultimeshBuffer(meshes, first, vertices, shown);
        }
        return null;
    }

    private static boolean large(Mesh[] part) {
        boolean large = false;
        for (Mesh mesh : part) {
            if (mesh.pass() != 0) return false;
            large |= mesh.painted().length >= LARGE_PART;
        }
        return large;
    }

    int bytes() {
        return vertices * STRIDE;
    }

    /** Writes the vertices of every large part, each once. */
    void write(ByteBuffer to) {
        int written = 0;
        for (int i = 0; i < meshes.length; i++) {
            for (int k = 0; k < meshes[i].length; k++) {
                // a copy's vertices are already there
                if (first[i][k] != written) continue;
                write(meshes[i][k], to);
                written += meshes[i][k].painted().length * 4;
            }
        }
    }

    private static void write(Mesh mesh, ByteBuffer to) {
        int[] data = mesh.data();
        for (int quad = 0; quad < mesh.painted().length; quad++) {
            boolean shaded = mesh.diffuse()[quad];
            for (int v = 0; v < 4; v++) {
                int in = (quad * 4 + v) * MultimeshRenderer.STRIDE;
                to.putInt(data[in]).putInt(data[in + 1]).putInt(data[in + 2]);
                int colour = data[in + 3];
                to.put((byte) colour)
                        .put((byte) (colour >> 8))
                        .put((byte) (colour >> 16))
                        .put((byte) (colour >> 24));
                to.putInt(data[in + 4]).putInt(data[in + 5]);
                to.putFloat(data[in + 6] & 0xFFFF).putFloat(data[in + 6] >>> 16);
                for (int n = 0; n < 3; n++) to.putFloat(shaded ? mesh.normals()[quad * 3 + n] : 0);
                to.putFloat(mesh.painted()[quad] ? 1 : 0);
            }
        }
    }

    /**
     * Makes ready to draw the parts of this machine, up to {@link #end}.
     *
     * @param state the state that says which faces are drawn
     * @return whether they can be drawn; if not, nothing has changed
     */
    boolean begin(MultimeshCondition.State state) {
        if (program < 0 || shown[state.ordinal()] < LARGE_MACHINE) return false;
        // another renderer's program has its own idea of what a vertex is, and may be there for this machine only
        if (card.program() != 0) return false;
        if (program == 0) program = card.link();
        if (program < 0) return false;
        if (array == 0 && !fill()) return false;
        seen = now;
        card.begin(program, array);
        return true;
    }

    /** Draws one mesh of one part, with the arguments {@link MultimeshRenderer} moves a quad by. */
    void draw(int part, int mesh, MultimeshAnimation.Part by, double x, double y, double z, int light, int paint) {
        values(VALUES, by.matrix, by.normals, by.shiftX, by.shiftY, by.shiftZ, x, y, z, light, paint);
        card.draw(VALUES, first[part][mesh], meshes[part][mesh].painted().length * 4);
    }

    /** Puts back what {@link #begin} found. */
    void end() {
        card.end();
    }

    /** Sets the shader's {@code part}. */
    static void values(
            FloatBuffer to,
            double[] m,
            double[] n,
            int shiftX,
            int shiftY,
            int shiftZ,
            double x,
            double y,
            double z,
            int light,
            int paint) {
        for (int row = 0; row < 3; row++) {
            int at = row * 4;
            double origin = row == 0 ? x : row == 1 ? y : z;
            to.put(at, (float) m[at]);
            to.put(at + 1, (float) m[at + 1]);
            to.put(at + 2, (float) m[at + 2]);
            to.put(at + 3, (float) (m[at] * shiftX + m[at + 1] * shiftY + m[at + 2] * shiftZ + m[at + 3] + origin));
            for (int k = 0; k < 3; k++) to.put(12 + at + k, (float) n[row * 3 + k]);
        }
        to.put(24, (paint >> 16 & 0xFF) / 255F);
        to.put(25, (paint >> 8 & 0xFF) / 255F);
        to.put(26, (paint & 0xFF) / 255F);
        to.put(28, light & 0xFFFF);
        to.put(29, light >>> 16);
    }

    private boolean fill() {
        ByteBuffer bytes = MemoryUtil.memAlloc(bytes());
        try {
            write(bytes);
            bytes.flip();
            int[] names = card.fill(bytes);
            if (names == null) {
                // there is no memory for the next machine either
                card.unlink(program);
                program = -1;
                return false;
            }
            array = names[0];
            buffer = names[1];
        } finally {
            MemoryUtil.memFree(bytes);
        }
        FILLED.add(this);
        return true;
    }

    /** Gives the graphics memory back. */
    void free() {
        if (FILLED.remove(this)) delete();
    }

    private void delete() {
        card.delete(array, buffer);
        array = buffer = 0;
    }

    /**
     * One client tick: gives back the memory of machines that have not been drawn for long. A machine that is broken or
     * unloaded is only forgotten, so this is where its memory goes.
     */
    static void tick() {
        now++;
        for (Iterator<MultimeshBuffer> all = FILLED.iterator(); all.hasNext(); ) {
            MultimeshBuffer one = all.next();
            if (now - one.seen <= UNSEEN) continue;
            all.remove();
            one.delete();
        }
    }

    /** Draws with another graphics card from now on, for tests. */
    static void use(MultimeshCard other) {
        FILLED.clear();
        card = other;
        program = 0;
    }
}
