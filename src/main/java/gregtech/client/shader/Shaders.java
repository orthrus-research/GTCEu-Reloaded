package gregtech.client.shader;

import dev.orthlib.client.program.ProgramContext;
import dev.orthlib.client.program.ProgramDefinition;
import dev.orthlib.client.program.ProgramResource;
import dev.orthlib.client.program.UniformSpec;
import dev.orthlib.client.program.UniformValue;
import gregtech.api.GTValues;
import gregtech.api.util.GTLog;
import gregtech.common.ConfigHolder;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.shader.Framebuffer;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL;

/**
 * GTCEu's full-image shader programs, held by OrthLib's program resources on the client's GL context. Each program
 * pairs {@code image.vert} with one fragment shader from {@code assets/gregtech/shaders}, is compiled the first time
 * it is used and again when the shaders are reloaded, and draws nothing while shaders are off or unavailable.
 */
@SideOnly(Side.CLIENT)
public final class Shaders {

    /** Set on every program by {@link #renderFullImageInFBO}: the target framebuffer's size in pixels. */
    public static final String RESOLUTION = "u_resolution";

    private static final String VERTEX = "image.vert";

    private static @Nullable ProgramContext context;
    private static @Nullable Object contextToken;
    private static boolean unavailable;
    private static boolean loaded;
    private static long revision;

    private Shaders() {}

    /** A full-image program, with the uniforms its fragment shader declares. */
    public enum FullImage {
        IMAGE("image.frag", sampler("colourTexture")),
        SCANNING(
                "scanning.frag",
                value("u_time", UniformValue.Type.FLOAT),
                value("radius", UniformValue.Type.FLOAT),
                sampler("depthTexture"),
                value("u_zFar", UniformValue.Type.FLOAT),
                value("u_FOV", UniformValue.Type.FLOAT)),
        BLUR("blur.frag", sampler("originalTexture"), value("blurDir", UniformValue.Type.VEC2));

        private final String fragment;
        private final List<UniformSpec> uniforms;
        private @Nullable ProgramResource resource;

        FullImage(String fragment, UniformSpec... uniforms) {
            this.fragment = fragment;
            List<UniformSpec> declared = new ArrayList<>(List.of(uniforms));
            declared.add(value(RESOLUTION, UniformValue.Type.VEC2));
            this.uniforms = List.copyOf(declared);
        }

        /** The fragment shader's file name under {@code assets/gregtech/shaders}. */
        public String fragment() {
            return fragment;
        }

        /**
         * The uniforms of the program. Each is optional, so a driver may drop one the shader does not use; a sampler
         * reads texture unit 0 unless a value is given, and every other uniform needs a value at each draw.
         */
        public List<UniformSpec> uniforms() {
            return uniforms;
        }

        private static UniformSpec sampler(String name) {
            return new UniformSpec(name, UniformValue.Type.SAMPLER_2D, true, new UniformValue.Sampler2D(0));
        }

        private static UniformSpec value(String name, UniformValue.Type type) {
            return new UniformSpec(name, type, true, null);
        }
    }

    /** Compiles every full-image program again from its source; the previous program stays in use if one fails. */
    public static void initShaders() {
        ProgramContext programs = context();
        if (programs == null) return;
        loaded = true;

        String vertex = source(VERTEX);
        if (vertex == null) return;
        int built = 0;
        for (FullImage program : FullImage.values()) {
            String fragment = source(program.fragment);
            if (fragment == null) continue;
            if (program.resource == null) program.resource = programs.createResource();
            ProgramDefinition definition =
                    new ProgramDefinition(program.name().toLowerCase(Locale.ROOT), vertex, fragment, program.uniforms);
            ProgramResource.Replacement replacement = program.resource.replace(++revision, definition);
            if (replacement instanceof ProgramResource.Applied) {
                built++;
            } else if (replacement instanceof ProgramResource.Failed failed) {
                GTLog.logger.error(
                        "error while loading shader {} at stage {}: {}",
                        program.fragment,
                        failed.stage(),
                        failed.message());
            }
        }
        programs.drainRetirements();
        GTLog.logger.info("Built {} of {} GTCEu shader programs", built, FullImage.values().length);
    }

    public static boolean allowedShader() {
        return OpenGlHelper.shadersSupported && ConfigHolder.client.shader.useShader;
    }

    /**
     * Draws the bound texture through {@code program} over the whole of {@code fbo}, with the uniform values given
     * and {@link #RESOLUTION} set to the framebuffer's size. Returns {@code fbo}, drawn on only if the program is
     * available.
     */
    public static @Nullable Framebuffer renderFullImageInFBO(
            @Nullable Framebuffer fbo, FullImage program, Map<String, UniformValue> uniforms) {
        if (fbo == null || !allowedShader()) return fbo;
        ProgramResource.Borrow borrow = borrow(program);
        if (borrow == null) return fbo;

        Map<String, UniformValue> values = new HashMap<>(uniforms);
        values.put(RESOLUTION, new UniformValue.Float2(fbo.framebufferWidth, fbo.framebufferHeight));

        fbo.bindFramebuffer(true);
        try (ProgramContext.Binding ignored = borrow.bind(values)) {
            Tessellator tessellator = Tessellator.getInstance();
            BufferBuilder buffer = tessellator.getBuffer();
            buffer.begin(7, DefaultVertexFormats.POSITION_TEX);
            buffer.pos(-1, 1, 0).tex(0, 0).endVertex();
            buffer.pos(-1, -1, 0).tex(0, 1).endVertex();
            buffer.pos(1, -1, 0).tex(1, 1).endVertex();
            buffer.pos(1, 1, 0).tex(1, 0).endVertex();
            tessellator.draw();
        } finally {
            fbo.bindFramebuffer(false);
        }
        return fbo;
    }

    private static ProgramResource.@Nullable Borrow borrow(FullImage program) {
        if (context() == null) return null;
        if (!loaded) initShaders();
        if (program.resource == null) return null;
        return program.resource.borrow().orElse(null);
    }

    /** The program context of the current GL context, opened on first use and opened again if the context changed. */
    private static @Nullable ProgramContext context() {
        Object token = currentContext();
        if (context != null && token != contextToken) {
            context.contextLost();
            context = null;
            loaded = false;
            for (FullImage program : FullImage.values()) program.resource = null;
        }
        if (context != null || unavailable || token == null) return context;

        switch (ProgramContext.open(Shaders::requireClientThread, Shaders::currentContext)) {
            case ProgramContext.Opened opened -> {
                context = opened.context();
                contextToken = token;
            }
            case ProgramContext.Unavailable missing -> {
                unavailable = true;
                GTLog.logger.warn("GTCEu shaders are off: {}", missing.reason());
            }
        }
        return context;
    }

    private static @Nullable Object currentContext() {
        try {
            return GL.getCapabilities();
        } catch (IllegalStateException noContext) {
            return null;
        }
    }

    private static void requireClientThread() {
        if (!Minecraft.getMinecraft().isCallingFromMinecraftThread()) {
            throw new IllegalStateException("GTCEu shaders are used on the client thread only");
        }
    }

    private static @Nullable String source(String file) {
        String path = String.format("/assets/%s/shaders/%s", GTValues.MODID, file);
        try (InputStream stream = Shaders.class.getResourceAsStream(path)) {
            if (stream == null) throw new IOException("no resource " + path);
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            GTLog.logger.error("error while loading shader {}", file, exception);
            return null;
        }
    }
}
