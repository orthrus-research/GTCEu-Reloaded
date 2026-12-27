package gregtech.client.renderer.look;

import static org.junit.jupiter.api.Assertions.*;

import dev.orthlib.api.geometry.BoxFace;
import dev.orthlib.api.geometry.Point3;
import dev.orthlib.api.mesh.LightFloor;
import dev.orthlib.api.mesh.MeshMaterial;
import dev.orthlib.api.mesh.MeshPart;
import dev.orthlib.api.mesh.MeshQuad;
import dev.orthlib.api.mesh.MeshVertex;
import dev.orthlib.api.mesh.PartLayer;
import dev.orthlib.api.render.GameLayer;
import gregtech.Bootstrap;
import gregtech.api.GTValues;
import gregtech.api.look.LookKey;
import gregtech.api.look.MachineLook;
import gregtech.api.look.MachineMeshes;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** A mesh file's faces as a look gives them to a sink, and the files that are refused. */
class MeshLookTest {

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
        TestMeshes.turnOn();
    }

    private static final String SPRITE = "gregtech:blocks/test/face";

    private static final ResourceLocation MESH = new ResourceLocation("gregtech:meshes/macerator.json");

    /** A face on the north side of the block, in sixteenths, as a file holds one. */
    private static final String NORTH_FACE =
            "\"at\": [[0,0,0],[0,4,0],[8,4,0],[8,0,0]], " + "\"uv\": [[16,16],[16,12],[8,12],[8,16]]";

    private static String face(String role, String more) {
        return "{\"sprite\": \"face\", \"role\": \"" + role + "\"" + more + ", " + NORTH_FACE + "}";
    }

    private static MeshFile parse(String front) {
        return MeshFile.parse(new StringReader(file(front)), null);
    }

    private static String file(String front) {
        return "{\"format\": \"orthrus:mesh/1\", \"front\": \"north\", \"sprites\": {\"face\": \"" + SPRITE
                + "\"}, \"parts\": {\"body\": [], \"front_open\": [" + front
                + "], \"front_plate\": [], \"top_open\": [], \"top_plate\": []}}";
    }

    private static List<MeshPart> describe(MeshFile file, EmissivePolicy policy, LookState state) {
        LookSink sink = new LookSink(policy);
        sink.tint(2);
        new MeshLook(file.sprites(), file.parts().get("front_open")).describe(state, sink);
        return sink.parts();
    }

    private static LookState idle(EnumFacing front) {
        return new LookState(front, false, true);
    }

    @Test
    void eachFaceTakesTheTintOfItsRole() {
        MeshFile file = parse(face("paint", ", \"cull\": \"north\"") + "," + face("plain", ""));
        List<MeshPart> parts = describe(file, EmissivePolicy.DECLARED, idle(EnumFacing.NORTH));
        assertEquals(1, parts.size());
        List<MeshQuad> quads = parts.get(0).mesh().quads();
        List<MeshMaterial> materials = parts.get(0).mesh().materials();
        assertEquals(LookSink.PAINT_TINT, materials.get(quads.get(0).material()).tintIndex());
        assertEquals(-1, materials.get(quads.get(1).material()).tintIndex());
        assertEquals(Optional.of(BoxFace.MIN_Z), quads.get(0).cullFace());
        assertEquals(Optional.empty(), quads.get(1).cullFace());
        assertEquals(0.5F, quads.get(0).vertices().get(2).u());
        assertEquals(0.75F, quads.get(0).vertices().get(2).v());
    }

    @Test
    void aGlowingFaceGoesWhereAnEmissiveOneGoes() {
        MeshFile file = parse(face("glow", ""));
        for (EmissivePolicy policy : EmissivePolicy.values()) {
            List<MeshPart> parts = describe(file, policy, idle(EnumFacing.NORTH));
            assertEquals(1, parts.size());
            PartLayer layer = parts.get(0).layer();
            LightFloor floor = parts.get(0).mesh().materials().get(0).lightFloor();
            switch (policy) {
                case DECLARED -> assertEquals(PartLayer.declared(LookSink.BLOOM), layer);
                case FALLBACK -> assertEquals(PartLayer.game(GameLayer.CUTOUT), layer);
                case PLAIN -> assertEquals(PartLayer.game(GameLayer.CUTOUT_MIPPED), layer);
            }
            assertEquals(policy == EmissivePolicy.PLAIN ? LightFloor.none() : LightFloor.full(), floor);
        }
    }

    @Test
    void aFaceOfOneStateIsDrawnOnlyThen() {
        MeshFile file = parse(face("plain", ", \"state\": \"idle\"") + "," + face("glow", ", \"state\": \"active\""));
        PartLayer plain = PartLayer.game(GameLayer.CUTOUT_MIPPED);
        PartLayer glow = PartLayer.declared(LookSink.BLOOM);
        for (LookState state : LookState.ALL) {
            List<MeshPart> parts = describe(file, EmissivePolicy.DECLARED, state);
            assertEquals(1, parts.size());
            assertEquals(
                    state.active() && state.workingEnabled() ? glow : plain,
                    parts.get(0).layer(),
                    "" + state);
        }
    }

    @Test
    void aMeshTurnsWithItsFrontAndItsTextureStaysOnItsCorners() {
        MeshFile file = parse(face("paint", ", \"cull\": \"north\""));
        MeshQuad north = describe(file, EmissivePolicy.PLAIN, idle(EnumFacing.NORTH))
                .get(0)
                .mesh()
                .quads()
                .get(0);
        for (EnumFacing front : EnumFacing.HORIZONTALS) {
            MeshQuad turned = describe(file, EmissivePolicy.PLAIN, idle(front))
                    .get(0)
                    .mesh()
                    .quads()
                    .get(0);
            assertEquals(Optional.of(LookSink.boxFace(front)), turned.cullFace(), "culled by the front");
            for (int i = 0; i < 4; i++) {
                MeshVertex before = north.vertices().get(i),
                        after = turned.vertices().get(i);
                assertEquals(before.u(), after.u());
                assertEquals(before.v(), after.v());
                Point3 at = after.position();
                double plane = front.getAxis() == EnumFacing.Axis.X ? at.x() : at.z();
                assertEquals(front.getAxisDirection().getOffset() > 0 ? 1 : 0, plane, "on the front " + front);
                assertEquals(before.position().y(), at.y());
            }
        }
    }

    @Test
    void aTakenSideIsPlatedAndAFreeOneOpen() {
        assertEquals(List.of("body", "front_open", "top_open"), MeshLook.parts(false, false));
        assertEquals(List.of("body", "front_plate", "top_open"), MeshLook.parts(true, false));
        assertEquals(List.of("body", "front_open", "top_plate"), MeshLook.parts(false, true));
        assertEquals(List.of("body", "front_plate", "top_plate"), MeshLook.parts(true, true));
    }

    @Test
    void theMaceratorsMeshHasEveryPartAndItsTextures() {
        MeshFile file = Meshes.read(TestMeshes.classpath(), MESH);
        assertNotNull(file);
        assertEquals(MeshFile.PARTS.size(), file.parts().size());
        file.parts().forEach((part, faces) -> assertFalse(faces.isEmpty(), part));
        file.textures().forEach(sprite -> assertTrue(CubeLookDigestTest.hasTexture(sprite), sprite));
    }

    @Test
    void aMissingOrBrokenFileGivesNoMesh() {
        assertNull(Meshes.read(TestMeshes.classpath(), new ResourceLocation("gregtech:meshes/absent.json")));
        assertNull(Meshes.read(TestMeshes.classpath(), new ResourceLocation("gregtech:meshes/cut_off.json")));
    }

    @Test
    void aPacksFileReplacesOursAndABadOneLeavesNone() {
        String face = face("paint", "");
        assertDraws(file(face), 1);
        assertDraws(file(face + "," + face), 2);
        assertDraws("{", null);
        assertDraws(file(face.replace("[8,0,0]]", "[17,0,0]]")), null);
        assertDraws(file(face).replace(SPRITE, "gregtech:blocks/test/absent"), null);
    }

    @Test
    void aMeshWhoseTextureIsMissingIsLeftOut() {
        Map<String, String> pack = new HashMap<>();
        pack.put("gregtech:textures/blocks/objects/macerator/drums.png", null);
        Meshes.load(TestMeshes.pack(pack));
        try {
            assertNull(Meshes.find("macerator"));
            assertEquals(Set.of(), Meshes.sprites());
        } finally {
            Meshes.load(TestMeshes.classpath());
        }
    }

    @Test
    void aMeshWithASpriteTheAtlasCouldNotTakeIsLeftOut() {
        Meshes.load(TestMeshes.classpath());
        Meshes.keepStitched(sprite -> true);
        assertNotNull(Meshes.find("macerator"));
        Meshes.keepStitched(sprite -> !sprite.endsWith("/drums"));
        assertNull(Meshes.find("macerator"));
        Meshes.load(TestMeshes.classpath());
    }

    /** Reads a pack's file over ours: a mesh of so many faces, or none. */
    private static void assertDraws(String json, Integer faces) {
        Map<String, String> pack = new HashMap<>();
        pack.put(MESH.toString(), json);
        pack.put("gregtech:textures/blocks/test/face.png", "");
        MeshFile mesh = Meshes.read(TestMeshes.pack(pack), MESH);
        if (faces == null) {
            assertNull(mesh, json);
        } else {
            assertEquals(faces, mesh.parts().get("front_open").size(), json);
        }
    }

    @Test
    void aSliverThinnerThanTheGridIsRefused() {
        // apart in floats as authored, but together once turned to the far edge
        String face = face("paint", "").replace("[8,4,0],[8,0,0]]", "[0.0000001,4,0],[0.0000001,0,0]]");
        assertThrows(RuntimeException.class, () -> parse(face));
        assertDraws(file(face), null);
    }

    @Test
    void aFaceBentByAboutAMillionthOfASixteenthIsRefused() {
        // one corner 2^-24 of a block, or 2^-20 sixteenths, off the plane of the other three
        String face = face("paint", "").replace("[8,0,0]]", "[8,0,0.00000095367431640625]]");
        assertThrows(RuntimeException.class, () -> parse(face));
        assertDraws(file(face), null);
    }

    @Test
    void aFaceFlatOnlyAtFinerStepsThanTheGridIsFlatAtEveryFront() {
        // tilted, with corners near zero finer than a float holds once turned to the far side
        String face = "{\"sprite\": \"face\", \"role\": \"plain\", "
                + "\"at\": [[0.00000001,0,0.00000001],[0.00000001,4,0.00000001],[8,4,8],[8,0,8]], "
                + "\"uv\": [[16,16],[16,12],[8,12],[8,16]]}";
        MeshFile file = parse(face);
        for (EnumFacing front : EnumFacing.HORIZONTALS) {
            assertEquals(1, describe(file, EmissivePolicy.PLAIN, idle(front)).size(), "" + front);
        }
    }

    @Test
    void aFileWithAParentDrawsItsFacesWithItsOwnSprites() {
        String other = "gregtech:blocks/test/other";
        MeshFile parent = parse(face("paint", ""));
        MeshFile child =
                MeshFile.parse(new StringReader(child("\"sprites\": {\"face\": \"" + other + "\"}")), name -> parent);
        assertSame(parent.parts(), child.parts());
        assertEquals(Map.of("face", other), child.sprites());
        assertEquals(Map.of("face", SPRITE), parent.sprites());

        Map<String, String> pack =
                parentPack(child("\"sprites\": {\"face\": \"" + other + "\"}"), file(face("paint", "")));
        pack.put("gregtech:textures/blocks/test/other.png", "");
        // the parent's own texture is not needed where it is replaced
        pack.put("gregtech:textures/blocks/test/face.png", null);
        MeshFile read = Meshes.read(TestMeshes.pack(pack), CHILD);
        assertNotNull(read);
        assertEquals(Map.of("face", other), read.sprites());
    }

    @Test
    void aFileWithAParentThatCannotBeTakenIsRefused() {
        String good = file(face("paint", ""));
        assertNotNull(Meshes.read(TestMeshes.pack(parentPack(child(null), good)), CHILD));
        for (String file : List.of(
                child("\"sprites\": {\"lid\": \"" + SPRITE + "\"}"),
                child("\"parts\": {}"),
                child(null).replace("macerator", "gregtech:macerator"))) {
            assertNull(Meshes.read(TestMeshes.pack(parentPack(file, good)), CHILD), file);
        }
        for (String parent : Arrays.asList(null, "{")) {
            assertNull(Meshes.read(TestMeshes.pack(parentPack(child(null), parent)), CHILD), "" + parent);
        }
        // a parent with a parent of its own, which is there and good
        Map<String, String> nested = parentPack(child(null), child(null).replace("macerator", "other"));
        nested.put("gregtech:meshes/other.json", good);
        assertNull(Meshes.read(TestMeshes.pack(nested), CHILD));
    }

    @Test
    void eachTierOfTheMaceratorHasItsOwnStrip() {
        Set<String> strips = new HashSet<>();
        for (int tier = GTValues.LV; tier <= GTValues.OpV; tier++) {
            String name = MachineMeshes.tierName("macerator", tier);
            MeshFile mesh =
                    Meshes.read(TestMeshes.classpath(), new ResourceLocation("gregtech:meshes/" + name + ".json"));
            assertNotNull(mesh, name);
            String suffix = GTValues.VN[tier].toLowerCase(Locale.ROOT);
            String strip = tier == GTValues.LV ? "tier" : "tier_" + suffix;
            assertEquals(
                    "gregtech:blocks/objects/macerator/" + strip, mesh.sprites().get("tier"), name);
            assertTrue(strips.add(mesh.sprites().get("tier")), name);
            Map<String, String> metals = new HashMap<>();
            for (String hull : List.of("hull_front", "hull_plate", "hull_side", "hull_top")) {
                metals.put(hull, "gregtech:blocks/objects/macerator/" + hull + '_' + suffix);
                assertEquals(
                        "gregtech:blocks/objects/macerator/" + hull,
                        mesh.sprites().get(hull),
                        name);
            }
            assertEquals(metals, mesh.unpainted(), name);
        }
        Meshes.load(TestMeshes.classpath());
        assertEquals(Meshes.NAMES.size(), Meshes.all().size());
        Meshes.NAMES.forEach(name ->
                assertSame(Meshes.find("macerator").parts(), Meshes.find(name).parts(), name));
    }

    private static final String OTHER = "gregtech:blocks/test/other";

    private static String unpaintedFile(String key, String faces) {
        return file(faces).replace("\"parts\"", "\"unpainted\": {\"" + key + "\": \"" + OTHER + "\"}, \"parts\"");
    }

    @Test
    void anUnpaintedSpriteTakesItsKeysPlaceWithoutTint() {
        String lid = face("paint", "").replace("\"face\",", "\"lid\",");
        MeshFile file = MeshFile.parse(
                new StringReader(unpaintedFile("face", face("paint", "") + "," + lid)
                        .replace("\"sprites\": {", "\"sprites\": {\"lid\": \"" + SPRITE + "\", ")),
                null);
        for (boolean unpainted : new boolean[] {false, true}) {
            LookSink sink = new LookSink(EmissivePolicy.PLAIN);
            new MeshLook(
                            file.sprites(),
                            unpainted ? file.unpainted() : Map.of(),
                            file.parts().get("front_open"))
                    .describe(idle(EnumFacing.NORTH), sink);
            MeshPart part = sink.parts().get(0);
            List<MeshMaterial> materials = part.mesh().quads().stream()
                    .map(quad -> part.mesh().materials().get(quad.material()))
                    .toList();
            assertEquals(unpainted ? OTHER : SPRITE, materials.get(0).spriteId());
            assertEquals(unpainted ? -1 : LookSink.PAINT_TINT, materials.get(0).tintIndex());
            // a key with no unpainted sprite is drawn as it is painted
            assertEquals(SPRITE, materials.get(1).spriteId());
            assertEquals(LookSink.PAINT_TINT, materials.get(1).tintIndex());
        }
    }

    @Test
    void anUnpaintedEntryForNoSpriteIsRefused() {
        String face = face("paint", "");
        assertThrows(RuntimeException.class, () -> MeshFile.parse(new StringReader(unpaintedFile("lid", face)), null));
    }

    @Test
    void aFileWithAParentReplacesItsUnpaintedEntries() {
        MeshFile parent = MeshFile.parse(new StringReader(unpaintedFile("face", face("paint", ""))), null);
        String third = "gregtech:blocks/test/third";
        MeshFile child =
                MeshFile.parse(new StringReader(child("\"unpainted\": {\"face\": \"" + third + "\"}")), name -> parent);
        assertEquals(Map.of("face", third), child.unpainted());
        assertEquals(Map.of("face", SPRITE), child.sprites());
        assertEquals(Map.of("face", OTHER), parent.unpainted());
        assertEquals(
                Map.of("face", OTHER),
                MeshFile.parse(new StringReader(child(null)), name -> parent).unpainted());
        String unknown = child("\"unpainted\": {\"lid\": \"" + third + "\"}");
        assertThrows(RuntimeException.class, () -> MeshFile.parse(new StringReader(unknown), name -> parent));
        MeshFile bare = parse(face("paint", ""));
        String added = child("\"unpainted\": {\"face\": \"" + third + "\"}");
        assertThrows(RuntimeException.class, () -> MeshFile.parse(new StringReader(added), name -> bare));
    }

    @Test
    void anUnpaintedSpriteMustHaveItsTexture() {
        Map<String, String> pack = new HashMap<>();
        pack.put(MESH.toString(), unpaintedFile("face", face("paint", "")));
        pack.put("gregtech:textures/blocks/test/face.png", "");
        assertNull(Meshes.read(TestMeshes.pack(pack), MESH));
        pack.put("gregtech:textures/blocks/test/other.png", "");
        assertNotNull(Meshes.read(TestMeshes.pack(pack), MESH));
        pack.put(MESH.toString(), null);
    }

    private static final ResourceLocation CHILD = new ResourceLocation("gregtech:meshes/child.json");

    private static String child(String more) {
        return "{\"format\": \"orthrus:mesh/1\", \"parent\": \"macerator\"" + (more == null ? "" : ", " + more) + "}";
    }

    private static Map<String, String> parentPack(String child, String parent) {
        Map<String, String> pack = new HashMap<>();
        pack.put(CHILD.toString(), child);
        pack.put(MESH.toString(), parent);
        pack.put("gregtech:textures/blocks/test/face.png", "");
        return pack;
    }

    @Test
    void aMeshIsDrawnOnlyFromLooksThatHoldIt() {
        Map<String, String> pack = new HashMap<>();
        pack.put(MESH.toString(), null);
        try {
            TestMeshes.unbake();
            Meshes.load(TestMeshes.classpath());
            assertFalse(add("macerator"), "nothing baked");
            Meshes.load(TestMeshes.pack(pack));
            TestMeshes.bake();
            Meshes.load(TestMeshes.classpath());
            assertFalse(add("macerator"), "read since the bake");
            TestMeshes.bake();
            assertTrue(add("macerator"));
            assertFalse(add("unknown"));
            Meshes.load(TestMeshes.pack(pack));
            assertTrue(add("macerator"), "the looks still hold it");
        } finally {
            Meshes.load(TestMeshes.classpath());
            TestMeshes.unbake();
        }
    }

    private static boolean add(String mesh) {
        return MeshLook.add(new MachineLook.Builder(), mesh, EnumFacing.NORTH, false, false, false, false);
    }

    @Test
    void onlyOurOwnMeshKeysAreExemptFromParity() {
        for (String part : MeshFile.PARTS) {
            assertTrue(isMeshed(MeshLook.key("macerator", part)), part);
        }
        for (String key : List.of(
                "addon:mesh/macerator/body",
                "gregtech:mesh/unknown/body",
                "gregtech:mesh/macerator/lid",
                "gregtech:machines/macerator")) {
            assertFalse(isMeshed(new LookKey(key)), key);
        }
    }

    private static boolean isMeshed(LookKey key) {
        MachineLook.Builder look = new MachineLook.Builder();
        look.add(key, EnumFacing.NORTH, false, false);
        return MeshLook.isMeshed(look.build(null, false, 0x3F, 0));
    }

    @Test
    void aFileTheBakeCouldNotTakeIsRefused() {
        String good = face("paint", "");
        assertDoesNotThrow(() -> parse(good));
        List<String> bad = new ArrayList<>(List.of(
                good.replace("\"face\",", "\"other\","),
                good.replace("\"paint\"", "\"shiny\""),
                face("paint", ", \"state\": \"paused\""),
                face("paint", ", \"cull\": \"front\""),
                good.replace("[8,0,0]]", "[8,0,0],[1,1,0]]"),
                good.replace("[8,0,0]]", "[8,0]]"),
                good.replace("[8,0,0]]", "[17,0,0]]"),
                good.replace("[8,0,0]]", "[8,0,4]]"),
                good.replace("[8,4,0]", "[1,1,0]"),
                // flat and convex in double precision, but two corners meet in the float precision of the bake
                good.replace("[8,0,0]]", "[8,3.9999999,0]]")));
        bad.add(String.join(",", java.util.Collections.nCopies(MeshFile.MAX_FACES + 1, good)));
        for (String face : bad) {
            assertThrows(RuntimeException.class, () -> parse(face), face);
        }
        for (String file : List.of(
                file(good).replace("mesh/1", "mesh/2"),
                file(good).replace("\"front\": \"north\"", "\"front\": \"south\""),
                file(good).replace("\"top_plate\": []", "\"lid\": []"),
                "[]")) {
            assertThrows(RuntimeException.class, () -> MeshFile.parse(new StringReader(file), null), file);
        }
    }
}
