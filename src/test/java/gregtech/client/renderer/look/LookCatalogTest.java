package gregtech.client.renderer.look;

import static org.junit.jupiter.api.Assertions.*;

import dev.orthlib.api.mesh.PartSelection;
import dev.orthlib.client.mesh.PartCatalog;
import dev.orthlib.client.render.TestRenderHost;
import gregtech.Bootstrap;
import gregtech.api.unification.material.info.MaterialIconSet;
import gregtech.client.renderer.EmissiveLayer;
import gregtech.client.renderer.ICubeRenderer;
import gregtech.client.renderer.texture.Textures;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The looks bake into one OrthLib part catalog, with a selection of parts for every renderer and state. */
class LookCatalogTest {

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
        TestMeshes.turnOn();
        Meshes.load(TestMeshes.classpath());
    }

    @Test
    void everyLookBakesWithEmissiveFacesInTheDeclaredLayer() {
        TestRenderHost host = new TestRenderHost();
        try {
            EmissiveLayer.init();
            assertNotNull(EmissiveLayer.declaredLayer(), "the emissive layer is declared");
            LookCatalog.Baked baked = LookCatalog.build(
                    EmissivePolicy.DECLARED,
                    CubeLookDigestTest::hasTexture,
                    TestMeshes.Sprite::new,
                    new Object(),
                    Map.of(LookSink.BLOOM, EmissiveLayer.declaredLayer()),
                    () -> {});
            checkSelections(baked);
            baked.catalog().close();
        } finally {
            EmissiveLayer.retire();
            host.close();
        }
    }

    @Test
    void everyLookBakesWithEmissiveTexturesOff() {
        LookCatalog.Baked baked = LookCatalog.build(
                EmissivePolicy.PLAIN,
                CubeLookDigestTest::hasTexture,
                TestMeshes.Sprite::new,
                new Object(),
                Map.of(),
                () -> {});
        checkSelections(baked);
        baked.catalog().close();
        assertFalse(baked.catalog().isUsable(new Object()), "a closed catalog is retired");
    }

    private static void checkSelections(LookCatalog.Baked baked) {
        PartCatalog catalog = baked.catalog();
        assertEquals(Textures.CUBE_RENDERER_REGISTRY.size(), baked.selections().size(), "every renderer has a look");
        Set<Integer> used = new HashSet<>();
        int quads = 0;
        for (Map.Entry<ICubeRenderer, PartSelection[]> entry :
                baked.selections().entrySet()) {
            assertEquals(LookState.ALL.size(), entry.getValue().length);
            for (PartSelection selection : entry.getValue()) {
                assertNotNull(selection);
                for (int i = 0; i < selection.size(); i++) used.add(selection.part(i));
            }
        }
        assertEquals(ShapeLooks.all().keySet(), baked.shapes().keySet(), "every shape has a look");
        for (PartSelection[] byState : baked.shapes().values()) {
            assertEquals(LookState.ALL.size(), byState.length);
            for (PartSelection selection : byState) {
                for (int i = 0; i < selection.size(); i++) used.add(selection.part(i));
            }
        }
        assertEquals(PipeLooks.all().keySet(), baked.pipes().keySet(), "every pipe has a look");
        baked.pipes()
                .values()
                .forEach(byCode -> byCode.values().forEach(parts -> {
                    for (int part : parts) used.add(part);
                }));
        assertEquals(
                MaterialIconSet.ICON_SETS.size(), baked.frames().size(), "every icon set has its own frame sprite");
        baked.frames().values().forEach(bySide -> {
            assertEquals(6, bySide.length);
            for (int[] parts : bySide) for (int part : parts) used.add(part);
        });
        assertEquals(catalog.partCount(), baked.culls().size(), "every part has its quads' cull sides");
        for (int part = 0; part < catalog.partCount(); part++)
            assertEquals(catalog.quads(part).size(), baked.culls().get(part).length);
        for (int part = 0; part < catalog.partCount(); part++)
            quads += catalog.quads(part).size();
        assertEquals(catalog.partCount(), used.size(), "every part is selected, and only those");
        assertEquals(catalog.quadCount(), quads);
        int described = baked.selections().size() * LookState.ALL.size() * 2;
        for (var byCode : baked.pipes().values()) described += byCode.size();
        assertTrue(catalog.partCount() < described, "equal parts shared");
    }
}
