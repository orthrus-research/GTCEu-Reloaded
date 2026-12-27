package gregtech.client.shader;

import static org.junit.jupiter.api.Assertions.*;

import dev.orthlib.client.program.UniformSpec;
import dev.orthlib.client.program.UniformValue;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class ShadersTest {

    private static final Pattern UNIFORM = Pattern.compile("(?m)^\\s*uniform\\s+(\\w+)\\s+(\\w+)\\s*;");

    @Test
    void everyProgramDeclaresExactlyTheUniformsOfItsShaders() throws IOException {
        for (Shaders.FullImage program : Shaders.FullImage.values()) {
            Map<String, UniformValue.Type> inSource = new TreeMap<>();
            readUniforms("image.vert", inSource);
            readUniforms(program.fragment(), inSource);
            // Set on every program, though image.frag does not read it.
            inSource.putIfAbsent(Shaders.RESOLUTION, UniformValue.Type.VEC2);

            Map<String, UniformValue.Type> declared = new TreeMap<>();
            for (UniformSpec spec : program.uniforms()) {
                assertNull(declared.put(spec.name(), spec.type()), program + " declares " + spec.name() + " twice");
            }
            assertEquals(inSource, declared, program.name());
        }
    }

    @Test
    void samplersReadTextureUnitZeroAndOtherUniformsAreGivenEachDraw() {
        for (Shaders.FullImage program : Shaders.FullImage.values()) {
            for (UniformSpec spec : program.uniforms()) {
                assertTrue(spec.optional(), program + " " + spec.name());
                if (spec.type() == UniformValue.Type.SAMPLER_2D) {
                    assertEquals(new UniformValue.Sampler2D(0), spec.defaultValue(), program + " " + spec.name());
                } else {
                    assertNull(spec.defaultValue(), program + " " + spec.name());
                }
            }
        }
    }

    private static void readUniforms(String file, Map<String, UniformValue.Type> into) throws IOException {
        String text;
        try (InputStream stream = ShadersTest.class.getResourceAsStream("/assets/gregtech/shaders/" + file)) {
            assertNotNull(stream, file);
            text = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        Matcher matcher = UNIFORM.matcher(text);
        while (matcher.find()) {
            into.put(matcher.group(2), type(file, matcher.group(1)));
        }
    }

    private static UniformValue.Type type(String file, String glsl) {
        return switch (glsl) {
            case "float" -> UniformValue.Type.FLOAT;
            case "vec2" -> UniformValue.Type.VEC2;
            case "vec3" -> UniformValue.Type.VEC3;
            case "vec4" -> UniformValue.Type.VEC4;
            case "int" -> UniformValue.Type.INT;
            case "bool" -> UniformValue.Type.BOOL;
            case "mat4" -> UniformValue.Type.MAT4;
            case "sampler2D" -> UniformValue.Type.SAMPLER_2D;
            default -> fail(file + " declares a uniform of type " + glsl + ", which OrthLib's programs do not take");
        };
    }
}
