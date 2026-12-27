package gregtech.client.renderer.look;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.Bootstrap;
import gregtech.client.renderer.ICubeRenderer;
import gregtech.client.renderer.texture.Textures;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import net.minecraft.util.EnumFacing;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** What of a moving part is drawn with a casing whose renderer has no baked look. */
class MultimeshMovingFacesTest {

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
        TestMeshes.turnOn();
        Meshes.load(TestMeshes.classpath());
    }

    @Test
    void aCasingWithoutALookLeavesOnlyTheCasingFacesOut() {
        // as an addon's renderer that registers no look
        ICubeRenderer without = (ICubeRenderer) java.lang.reflect.Proxy.newProxyInstance(
                ICubeRenderer.class.getClassLoader(), new Class<?>[] {ICubeRenderer.class}, (proxy, method, args) -> {
                    if (method.getName().equals("hashCode")) return System.identityHashCode(proxy);
                    if (method.getName().equals("equals")) return proxy == args[0];
                    return null;
                });
        LookState state = LookState.of(EnumFacing.NORTH);
        assertNull(MultimeshRenderer.casing(without, state), "not known yet while the looks are not baked");

        LookCatalog.publish(LookCatalog.build(
                EmissivePolicy.PLAIN,
                CubeLookDigestTest::hasTexture,
                TestMeshes.Sprite::new,
                new Object(),
                Map.of(),
                () -> {}));
        try {
            MultimeshCatalog.Casing casing = MultimeshRenderer.casing(without, state);
            assertNotNull(casing);
            for (EnumFacing side : EnumFacing.VALUES)
                assertTrue(casing.shown(side).isEmpty());
            ICubeRenderer known =
                    Textures.CUBE_RENDERER_REGISTRY.values().iterator().next();
            assertNotNull(MultimeshRenderer.casing(known, state));

            MultimeshCatalog catalog = MultimeshCatalogTest.bake(model(), EmissivePolicy.PLAIN);
            MultimeshTurn turn = MultimeshTurn.of(EnumFacing.NORTH, EnumFacing.NORTH, false);
            MultimeshAnimation animation =
                    new MultimeshAnimation(catalog.model().at(1), turn, MultimeshCondition.State.IDLE);
            MultimeshRenderer.Mesh[][] meshes =
                    MultimeshRenderer.meshes(catalog, animation, turn, casing, Map.of(), tank -> null);
            assertEquals(1, meshes.length);
            // the plain face, and not the casing face beside it
            assertEquals(1, meshes[0].length);
            assertEquals(1, meshes[0][0].painted().length);
        } finally {
            LookCatalog.publish(null);
        }
    }

    /** One turning part with a face of the casing and a face of its own. */
    private static MultimeshFile model() {
        String text = "{\"format\": \"orthrus:multimesh/1\", \"front\": \"north\", \"names\": {\"values\": [],"
                + " \"places\": [], \"classes\": [], \"tanks\": [], \"points\": []}, \"materials\": {\"c\":"
                + " {\"sprite\": \"@casing\", \"role\": \"plain\"}, \"m\": {\"sprite\": \"gregtech:blocks/own\","
                + " \"role\": \"plain\"}}, \"pieces\": {\"p\": {\"cells\": {\"own\": [[0,0,0]]}, \"body\": [],"
                + " \"moving\": [{\"name\": \"a\", \"light\": [0,1,0], \"motion\": {\"kind\": \"turn\", \"pivot\":"
                + " [512,512,512], \"axis\": [0,1,0], \"driver\": {\"kind\": \"clock\", \"period\": 40, \"in\":"
                + " [\"active\"]}}, \"groups\": [{\"faces\": {\"c\": [[[0,0,0,0,0],[1024,0,0,0,0],"
                + "[1024,1024,0,0,0],[0,1024,0,0,0]]], \"m\": [[[0,0,1024,0,0],[1024,0,1024,0,0],"
                + "[1024,1024,1024,0,0],[0,1024,1024,0,0]]]}}]}], \"points\": []}},"
                + " \"sizes\": [{\"count\": [1,1], \"pieces\": [\"p\"]}]}";
        return MultimeshReader.parse(text.getBytes(StandardCharsets.UTF_8));
    }
}
