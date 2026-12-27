package gregtech.client.shader;

import dev.orthlib.client.program.UniformValue;
import gregtech.api.util.GTLog;
import java.nio.ByteBuffer;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.shader.Framebuffer;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

/**
 * Draws a known image through each full-image program into a small framebuffer of its own and reads it back, so a
 * reload of the shaders shows that each program draws: no GL error, and every pixel of the target written. Runs on the
 * client thread; leaves the GL state as it found it, apart from the bound texture.
 */
@SideOnly(Side.CLIENT)
public final class ShaderDrawCheck {

    private static final int SIZE = 16;
    /** The source image: one colour, read by IMAGE and BLUR and, as depth, by SCANNING. */
    private static final float[] SOURCE = {0.25F, 0.5F, 0.75F, 1.0F};
    /** How far a channel may be from the expected value, in steps of 1/255. */
    private static final int TOLERANCE = 3;

    private ShaderDrawCheck() {}

    /** Checks every program and logs one line for each and a summary; returns how many programs drew. */
    public static int run() {
        int drew = 0;
        for (Shaders.FullImage program : Shaders.FullImage.values()) {
            String result = check(program);
            boolean ok = result.startsWith("ok");
            if (ok) drew++;
            GTLog.logger.info("GTCEu shader draw check {}: {}", program, result);
        }
        GTLog.logger.info("GTCEu shader draw check: {} of {} programs drew", drew, Shaders.FullImage.values().length);
        return drew;
    }

    private static String check(Shaders.FullImage program) {
        if (!OpenGlHelper.isFramebufferEnabled()) return "skipped: framebuffers are off";
        Framebuffer source = new Framebuffer(SIZE, SIZE, false);
        Framebuffer target = new Framebuffer(SIZE, SIZE, false);
        GlStateManager.pushAttrib();
        try {
            GL11.glDisable(GL11.GL_BLEND);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_CULL_FACE);

            source.setFramebufferColor(SOURCE[0], SOURCE[1], SOURCE[2], SOURCE[3]);
            source.framebufferClear();
            target.setFramebufferColor(0, 0, 0, 0);
            target.framebufferClear();
            int before = drainErrors();

            GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit);
            source.bindFramebufferTexture();
            Shaders.renderFullImageInFBO(target, program, uniforms(program));
            int drawError = GL11.glGetError();

            target.bindFramebuffer(false);
            ByteBuffer pixels = BufferUtils.createByteBuffer(SIZE * SIZE * 4);
            GL11.glReadPixels(0, 0, SIZE, SIZE, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
            int readError = GL11.glGetError();
            return judge(program, pixels, before, drawError, readError);
        } finally {
            GlStateManager.popAttrib();
            source.deleteFramebuffer();
            target.deleteFramebuffer();
            restoreFramebuffer();
        }
    }

    private static Map<String, UniformValue> uniforms(Shaders.FullImage program) {
        return switch (program) {
            case IMAGE -> Map.of();
            case BLUR -> Map.of("blurDir", new UniformValue.Float2(1, 0));
            // The source's red, 0.25, read as depth, lies a fraction of a block away: inside a ring of radius 5.
            case SCANNING ->
                Map.of(
                        "u_time", new UniformValue.Float1(0),
                        "radius", new UniformValue.Float1(5),
                        "u_zFar", new UniformValue.Float1(128),
                        "u_FOV", new UniformValue.Float1(70));
        };
    }

    private static String judge(
            Shaders.FullImage program, ByteBuffer pixels, int before, int drawError, int readError) {
        int written = 0;
        int matching = 0;
        int[] expected = expected(program);
        for (int i = 0; i < SIZE * SIZE; i++) {
            int[] rgba = rgba(pixels, i);
            if (rgba[0] != 0 || rgba[1] != 0 || rgba[2] != 0 || rgba[3] != 0) written++;
            if (expected == null || near(rgba, expected)) matching++;
        }
        int[] centre = rgba(pixels, SIZE / 2 * SIZE + SIZE / 2);
        boolean ok = drawError == GL11.GL_NO_ERROR
                && readError == GL11.GL_NO_ERROR
                && written == SIZE * SIZE
                && matching == SIZE * SIZE;
        return String.format(
                "%s; GL error after the draw 0x%x, after the read 0x%x (%d earlier errors cleared); %d of %d pixels"
                        + " written, %d as expected%s; centre RGBA %d %d %d %d",
                ok ? "ok" : "failed",
                drawError,
                readError,
                before,
                written,
                SIZE * SIZE,
                matching,
                expected == null ? " (any colour)" : "",
                centre[0],
                centre[1],
                centre[2],
                centre[3]);
    }

    /** What every pixel should read, or null where any written colour will do. */
    private static int[] expected(Shaders.FullImage program) {
        int r = Math.round(SOURCE[0] * 255);
        int g = Math.round(SOURCE[1] * 255);
        int b = Math.round(SOURCE[2] * 255);
        return switch (program) {
            // a copy of the source, and a blur of one colour, whose weights sum to 1, with full alpha
            case IMAGE, BLUR -> new int[] {r, g, b, 255};
            case SCANNING -> null;
        };
    }

    private static int[] rgba(ByteBuffer pixels, int index) {
        int at = index * 4;
        return new int[] {
            pixels.get(at) & 0xFF, pixels.get(at + 1) & 0xFF, pixels.get(at + 2) & 0xFF, pixels.get(at + 3) & 0xFF
        };
    }

    private static boolean near(int[] actual, int[] expected) {
        for (int i = 0; i < 4; i++) {
            if (Math.abs(actual[i] - expected[i]) > TOLERANCE) return false;
        }
        return true;
    }

    private static int drainErrors() {
        int count = 0;
        while (GL11.glGetError() != GL11.GL_NO_ERROR && count < 64) count++;
        return count;
    }

    private static void restoreFramebuffer() {
        Minecraft minecraft = Minecraft.getMinecraft();
        if (OpenGlHelper.isFramebufferEnabled()) {
            minecraft.getFramebuffer().bindFramebuffer(true);
        } else {
            OpenGlHelper.glBindFramebuffer(OpenGlHelper.GL_FRAMEBUFFER, 0);
            GlStateManager.viewport(0, 0, minecraft.displayWidth, minecraft.displayHeight);
        }
    }
}
