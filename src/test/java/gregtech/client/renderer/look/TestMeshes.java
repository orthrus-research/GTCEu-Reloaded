package gregtech.client.renderer.look;

import gregtech.common.ConfigHolder;
import java.io.FileNotFoundException;
import java.io.InputStream;
import java.util.Map;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;

/** The meshes and textures of the test class path, read as the game reads its resources. */
public final class TestMeshes {

    private TestMeshes() {}

    /** Turns the models on, which are off by default. The game state goes back after the test or class that asks. */
    public static void turnOn() {
        ConfigHolder.client.enableThreeDimensionalMachines = true;
    }

    public static Meshes.Source classpath() {
        return pack(Map.of());
    }

    /** Bakes the looks with the meshes read last, as the game does at model bake, and draws from them. */
    public static void bake() {
        LookCatalog.publish(LookCatalog.build(
                EmissivePolicy.PLAIN, CubeLookDigestTest::hasTexture, Sprite::new, new Object(), Map.of(), () -> {}));
    }

    /** Draws from no looks again, as before the first bake. */
    public static void unbake() {
        LookCatalog.publish(null);
    }

    /** The class path, with the files a pack holds over it: a text for each, or {@code null} for one that is not there. */
    static Meshes.Source pack(Map<String, String> files) {
        return file -> {
            String name = file.toString();
            InputStream stream = files.containsKey(name)
                    ? files.get(name) == null
                            ? null
                            : new java.io.ByteArrayInputStream(files.get(name).getBytes())
                    : TestMeshes.class.getResourceAsStream("/assets/" + file.getNamespace() + '/' + file.getPath());
            if (stream == null) throw new FileNotFoundException(name);
            return stream;
        };
    }

    /** A sprite of 16 by 16 pixels in a 256 by 256 atlas, standing in for a stitched one. */
    static final class Sprite extends TextureAtlasSprite {

        Sprite(String name) {
            super(name);
            setIconWidth(16);
            setIconHeight(16);
            initSprite(256, 256, 16, 32, false);
        }
    }
}
