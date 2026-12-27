package gregtech.client.renderer.look;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.Bootstrap;
import gregtech.api.look.LookKey;
import gregtech.api.look.Looks;
import gregtech.client.renderer.ICubeRenderer;
import gregtech.client.renderer.texture.Textures;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Every look key code both sides run can name binds, on the client, to a cube renderer that has a look. */
class LooksTest {

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
        TestMeshes.turnOn();
        Meshes.load(TestMeshes.classpath());
    }

    @Test
    void everyKeyHasALookOnTheClient() throws IllegalAccessException {
        List<String> failures = new ArrayList<>();
        for (Field field : Looks.class.getFields()) {
            if (field.getType() != LookKey.class) continue;
            LookKey key = (LookKey) field.get(null);
            if (ShapeLooks.find(key) != null) continue;
            ICubeRenderer renderer = LookKeys.find(key);
            if (renderer == null) {
                failures.add(field.getName() + ": no renderer for " + key);
            } else if (renderer.look(CubeLookDigestTest::hasTexture) == null) {
                failures.add(field.getName() + ": " + key + " has no look");
            }
        }
        for (LookKey key : Looks.VOLTAGE_CASINGS) {
            if (LookKeys.find(key) == null) failures.add("VOLTAGE_CASINGS: no renderer for " + key);
        }
        for (LookKey key : Looks.QUANTUM_STORAGE_FRAMES) {
            if (ShapeLooks.find(key) == null) failures.add("QUANTUM_STORAGE_FRAMES: no shape for " + key);
        }
        assertTrue(failures.isEmpty(), () -> String.join("\n", failures));
    }

    /** Each shape look draws only sprites the resource packs hold, and no shape key names a cube renderer too. */
    @Test
    void everyShapeIsDrawnFromTexturesThatExist() {
        List<String> failures = new ArrayList<>();
        ShapeLooks.all().forEach((key, look) -> {
            if (LookKeys.find(new LookKey(key)) != null) failures.add(key + " also names a cube renderer");
            for (LookState state : LookState.ALL) {
                LookSink sink = new LookSink(EmissivePolicy.DECLARED);
                look.describe(state, sink);
                sink.parts()
                        .forEach(part -> part.mesh().materials().forEach(material -> {
                            String sprite = material.spriteId();
                            if (!sprite.startsWith("minecraft:") && !CubeLookDigestTest.hasTexture(sprite)) {
                                failures.add(key + " " + state + ": no texture " + sprite);
                            }
                        }));
            }
        });
        assertTrue(failures.stream().distinct().toList().isEmpty(), () -> String.join("\n", failures));
    }

    /** Each key binds to the very renderer {@link Textures} holds under the same name, not one registered later. */
    @Test
    void eachKeyBindsToTheRendererOfItsName() throws ReflectiveOperationException {
        List<String> failures = new ArrayList<>();
        Set<String> named = new HashSet<>();
        for (Field field : Textures.class.getFields()) {
            if (!Modifier.isStatic(field.getModifiers()) || !ICubeRenderer.class.isAssignableFrom(field.getType())) {
                continue;
            }
            named.add(field.getName());
            LookKey key = (LookKey) Looks.class.getField(field.getName()).get(null);
            if (LookKeys.find(key) != field.get(null)) failures.add(field.getName() + " binds to another renderer");
        }
        for (int tier = 0; tier < Textures.VOLTAGE_CASINGS.length; tier++) {
            if (LookKeys.find(Looks.VOLTAGE_CASINGS.get(tier)) != Textures.VOLTAGE_CASINGS[tier]) {
                failures.add("VOLTAGE_CASINGS[" + tier + "] binds to another renderer");
            }
        }
        assertEquals(253, named.size(), "cube renderers Textures names");
        assertTrue(failures.isEmpty(), () -> String.join("\n", failures));
    }
}
