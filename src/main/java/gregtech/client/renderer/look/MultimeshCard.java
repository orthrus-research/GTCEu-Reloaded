package gregtech.client.renderer.look;

import gregtech.api.util.GTLog;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GLCapabilities;

/** What {@link MultimeshBuffer} asks of the graphics card. Client thread. */
@SideOnly(Side.CLIENT)
interface MultimeshCard {

    String SHADER = "/assets/gregtech/shaders/moving_part.vert";

    /** @return the program in use, 0 for the fixed functions */
    int program();

    /** @return the program that draws moving parts, or -1 where there can be none, which is logged */
    int link();

    /**
     * @param vertices as {@link MultimeshBuffer#write} leaves them
     * @return the vertex array and the buffer that hold them, or {@code null} where they cannot be held, which is logged
     */
    int @Nullable [] fill(ByteBuffer vertices);

    void delete(int array, int buffer);

    /** Deletes a program {@link #link} made, when nothing will be drawn with it any more. */
    void unlink(int program);

    /** Makes ready to draw while no program is in use, up to {@link #end}. */
    void begin(int program, int array);

    /**
     * @param part  the shader's uniform
     * @param first the first vertex
     */
    void draw(FloatBuffer part, int first, int vertices);

    /** Puts back what {@link #begin} found. */
    void end();

    MultimeshCard GAME = new MultimeshCard() {

        // the numbers that some drivers share with the fixed attributes keep clear of the colour and the lightmap's
        // place, whose current values the game goes on using
        private static final String[] ATTRIBUTES = {"position", "colour", "texture", "normal"};
        private static final int[] LOCATIONS = {0, 1, 6, 7};
        /** More errors than a driver keeps, so that reading them ends without a context too. */
        private static final int ERRORS = 16;

        private int uniform;

        @Override
        public int program() {
            return GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        }

        @Override
        public int link() {
            GLCapabilities can = GL.getCapabilities();
            if (!can.OpenGL30 || can.glBegin == 0) {
                GTLog.logger.info("Large moving parts go through the block buffer: no OpenGL 3.0 with fixed functions");
                return -1;
            }
            int linked = GL20.glCreateProgram();
            int shader = GL20.glCreateShader(GL20.GL_VERTEX_SHADER);
            try {
                if (linked == 0 || shader == 0) throw new IOException("the driver makes no program");
                GL20.glShaderSource(shader, source(can.GL_NV_fog_distance));
                GL20.glCompileShader(shader);
                GL20.glAttachShader(linked, shader);
                for (int i = 0; i < LOCATIONS.length; i++) {
                    GL20.glBindAttribLocation(linked, LOCATIONS[i], ATTRIBUTES[i]);
                }
                GL20.glLinkProgram(linked);
                if (GL20.glGetProgrami(linked, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
                    throw new IOException(GL20.glGetShaderInfoLog(shader) + GL20.glGetProgramInfoLog(linked));
                }
                uniform = GL20.glGetUniformLocation(linked, "part");
                return linked;
            } catch (IOException failure) {
                GTLog.logger.error(
                        "Large moving parts go through the block buffer: their shader does not work", failure);
                GL20.glDeleteProgram(linked);
                return -1;
            } finally {
                // goes with the program
                GL20.glDeleteShader(shader);
            }
        }

        @Override
        public int @Nullable [] fill(ByteBuffer vertices) {
            // errors other code left waiting are not ours
            outOfMemory();
            int bound = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
            int array = GL30.glGenVertexArrays();
            int buffer = GL15.glGenBuffers();
            boolean held = array != 0 && buffer != 0;
            if (held) {
                GL30.glBindVertexArray(array);
                GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, buffer);
                GL15.glBufferData(GL15.GL_ARRAY_BUFFER, vertices, GL15.GL_STATIC_DRAW);
                held = !outOfMemory();
                GL20.glVertexAttribPointer(LOCATIONS[0], 3, GL11.GL_FLOAT, false, MultimeshBuffer.STRIDE, 0);
                GL20.glVertexAttribPointer(LOCATIONS[1], 4, GL11.GL_UNSIGNED_BYTE, true, MultimeshBuffer.STRIDE, 12);
                GL20.glVertexAttribPointer(LOCATIONS[2], 4, GL11.GL_FLOAT, false, MultimeshBuffer.STRIDE, 16);
                GL20.glVertexAttribPointer(LOCATIONS[3], 4, GL11.GL_FLOAT, false, MultimeshBuffer.STRIDE, 32);
                for (int location : LOCATIONS) GL20.glEnableVertexAttribArray(location);
                GL30.glBindVertexArray(0);
                GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, bound);
            }
            if (held) return new int[] {array, buffer};
            GTLog.logger.error(
                    "Large moving parts of all machines go through the block buffer until restart: no graphics memory"
                            + " for {} bytes",
                    vertices.remaining());
            delete(array, buffer);
            return null;
        }

        private static boolean outOfMemory() {
            boolean out = false;
            for (int i = 0; i < ERRORS; i++) {
                int error = GL11.glGetError();
                if (error == GL11.GL_NO_ERROR) break;
                out |= error == GL11.GL_OUT_OF_MEMORY;
            }
            return out;
        }

        @Override
        public void delete(int array, int buffer) {
            GL30.glDeleteVertexArrays(array);
            GL15.glDeleteBuffers(buffer);
        }

        @Override
        public void unlink(int program) {
            GL20.glDeleteProgram(program);
        }

        @Override
        public void begin(int program, int array) {
            Minecraft.getMinecraft().getTextureManager().bindTexture(TextureMap.LOCATION_BLOCKS_TEXTURE);
            // the driver keeps what is changed here: asking it for the state would make it wait for its own thread, and
            // the game's record of the state stays right because all of it is put back
            GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_LIGHTING_BIT);
            // as the game draws the shared buffer
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glShadeModel(Minecraft.isAmbientOcclusionEnabled() ? GL11.GL_SMOOTH : GL11.GL_FLAT);
            GL20.glUseProgram(program);
            GL30.glBindVertexArray(array);
        }

        @Override
        public void draw(FloatBuffer part, int first, int vertices) {
            GL20.glUniform4fv(uniform, part);
            GL11.glDrawArrays(GL11.GL_QUADS, first, vertices);
        }

        @Override
        public void end() {
            GL30.glBindVertexArray(0);
            // nothing is drawn this way while another program is in use
            GL20.glUseProgram(0);
            GL11.glPopAttrib();
        }
    };

    /** @param radial whether the game's fog counts from the eye and not from its plane, as it does where it can */
    static String source(boolean radial) throws IOException {
        try (InputStream stream = MultimeshCard.class.getResourceAsStream(SHADER)) {
            if (stream == null) throw new IOException("no resource " + SHADER);
            String text = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            return radial ? text.replaceFirst("\n", "\n#define RADIAL_FOG\n") : text;
        }
    }
}
