package gregtech.client.renderer.look;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.orthlib.api.mesh.LightFloor;
import dev.orthlib.api.mesh.PartLayer;
import dev.orthlib.api.render.DeclaredLayer;
import dev.orthlib.api.render.GameLayer;
import dev.orthlib.api.render.RenderKey;
import dev.orthlib.client.render.TestRenderHost;
import gregtech.Bootstrap;
import gregtech.client.renderer.EmissiveLayer;
import gregtech.common.ConfigHolder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Function;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Multimesh models are baked into quads and turned as the format says. */
class MultimeshCatalogTest {

    private static final MultimeshTurn UNTURNED = turns().getFirst().turn();
    private static final TextureAtlasSprite STAND_IN = new Sprite("stand_in", 0);
    private static final MultimeshCatalog.Casing CASING =
            plain(side -> new Sprite("casing_" + side, 32 + 16 * side.getIndex()));
    private static final Map<String, TextureAtlasSprite> SPRITES = new HashMap<>();

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
        TestMeshes.turnOn();
    }

    /** A sprite of 16 by 16 pixels at a place of its own in a 256 by 256 atlas. */
    static final class Sprite extends TextureAtlasSprite {

        Sprite(String name, int x) {
            this(name, x, 16);
        }

        Sprite(String name, int x, int size) {
            super(name);
            setIconWidth(size);
            setIconHeight(size);
            initSprite(256, 256, x, 48, false);
        }
    }

    record Stand(JsonObject row, boolean flipped, MultimeshTurn turn) {}

    static List<Stand> turns() {
        Map<Character, EnumFacing> facings = Map.of(
                'N', EnumFacing.NORTH,
                'S', EnumFacing.SOUTH,
                'E', EnumFacing.EAST,
                'W', EnumFacing.WEST,
                'U', EnumFacing.UP,
                'D', EnumFacing.DOWN);
        List<Stand> stands = new ArrayList<>();
        for (boolean flipped : new boolean[] {false, true}) {
            for (JsonElement element : MultimeshSamples.json("turns.json").getAsJsonArray("turns")) {
                JsonObject row = element.getAsJsonObject();
                stands.add(new Stand(
                        row,
                        flipped,
                        MultimeshTurn.of(
                                facings.get(row.get("front").getAsString().charAt(0)),
                                facings.get(row.get("up").getAsString().charAt(0)),
                                flipped)));
            }
        }
        return stands;
    }

    private static List<String> accepted() {
        return MultimeshSamples.verdicts("accepted").asList().stream()
                .map(verdict -> verdict.getAsJsonObject().get("file").getAsString())
                .toList();
    }

    private static MultimeshFile parse(String file) {
        return MultimeshReader.parse(MultimeshSamples.bytes(file));
    }

    static MultimeshCatalog bake(MultimeshFile model, EmissivePolicy policy) {
        Map<RenderKey, DeclaredLayer<?>> layers = new HashMap<>();
        DeclaredLayer<?> bloom = EmissiveLayer.declaredLayer();
        if (bloom != null) layers.put(LookSink.BLOOM, bloom);
        return MultimeshCatalog.bake(
                model,
                policy,
                id -> SPRITES.computeIfAbsent(id, name -> new Sprite(name, 160)),
                STAND_IN,
                new Object(),
                layers,
                () -> {});
    }

    static List<MultimeshCatalog.Part> parts(MultimeshCatalog catalog) {
        List<MultimeshCatalog.Part> parts = new ArrayList<>();
        catalog.model().pieces().keySet().forEach(name -> {
            MultimeshCatalog.Piece piece = catalog.piece(name);
            List<MultimeshCatalog.Group> groups = new ArrayList<>();
            piece.slices().values().forEach(groups::addAll);
            groups.addAll(piece.states());
            piece.moving().forEach(moving -> groups.addAll(moving.groups()));
            groups.forEach(group -> parts.addAll(group.parts()));
        });
        return parts;
    }

    /** A casing of one solid, untinted sprite to a side, as a plain cube model shows it. */
    private static MultimeshCatalog.Casing plain(Function<EnumFacing, TextureAtlasSprite> sprites) {
        return MultimeshCatalog.Casing.of(side -> List.of(shown(
                side, new MultimeshCatalog.Look(sprites.apply(side), PartLayer.game(GameLayer.SOLID), -1, 0, true))));
    }

    /** A whole side of a cube with a look. */
    private static MultimeshCatalog.Shown shown(EnumFacing side, MultimeshCatalog.Look look) {
        BakedQuad quad = loose(side, look.sprite());
        return new MultimeshCatalog.Shown(look, MultimeshSpot.of(quad, side));
    }

    private static BakedQuad loose(EnumFacing side, TextureAtlasSprite sprite) {
        return MultimeshTestCube.quad(sprite, side, 0, 16, new float[] {0, 0, 16, 16}, 0, -1);
    }

    /** A part's quads in its own layer, with plain casing sprites. */
    private static List<BakedQuad> quads(MultimeshCatalog catalog, MultimeshCatalog.Part part, MultimeshTurn turn) {
        return catalog.quads(part, turn, CASING, part.layer());
    }

    /** How many faces of a model are drawn by it: all but the casing sides that its blocks draw. */
    private static int drawn(MultimeshFile model) {
        int faces = 0;
        for (MultimeshPiece piece : model.pieces().values()) {
            for (MultimeshGroup group : piece.body()) {
                for (Map.Entry<String, List<MultimeshFace>> entry :
                        group.faces().entrySet()) {
                    boolean casing = model.materials().get(entry.getKey()).casing();
                    for (MultimeshFace face : entry.getValue()) {
                        if (group.stateGroup() || !casing || face.side() == null) faces++;
                    }
                }
            }
            for (MultimeshPart part : piece.moving()) {
                for (MultimeshGroup group : part.groups()) faces += group.size();
            }
        }
        return faces;
    }

    @Test
    void everyValidSampleBakesAllButTheHandedOverSides() {
        TestRenderHost host = new TestRenderHost();
        EmissiveLayer.init();
        try {
            for (EmissivePolicy policy : EmissivePolicy.values()) {
                for (String file : accepted()) {
                    MultimeshFile model = parse(file);
                    MultimeshCatalog catalog = bake(model, policy);
                    int quads = 0;
                    for (MultimeshCatalog.Part part : parts(catalog)) {
                        quads += quads(catalog, part, UNTURNED).size();
                    }
                    assertEquals(drawn(model), quads, file + " " + policy);
                }
            }
        } finally {
            EmissiveLayer.retire();
            host.close();
        }
    }

    /**
     * Turning baked quads gives what baking the turned model gives. That model is turned as
     * {@link MultimeshTurnTest} holds against the format's table.
     */
    @Test
    void turnedQuadsAreThoseOfTheTurnedModel() {
        for (String file : accepted()) {
            MultimeshFile model = parse(file);
            MultimeshCatalog catalog = bake(model, EmissivePolicy.FALLBACK);
            List<MultimeshCatalog.Part> parts = parts(catalog);
            for (Stand stand : turns()) {
                MultimeshCatalog direct = bake(model.turned(stand.turn()), EmissivePolicy.FALLBACK);
                List<MultimeshCatalog.Part> directParts = parts(direct);
                assertEquals(parts.size(), directParts.size(), file);
                for (int i = 0; i < parts.size(); i++) {
                    assertSame(quads(catalog, parts.get(i), stand.turn()), quads(catalog, parts.get(i), stand.turn()));
                    assertQuads(
                            quads(direct, directParts.get(i), UNTURNED),
                            quads(catalog, parts.get(i), stand.turn()),
                            file + " " + stand.row() + " " + stand.flipped());
                }
            }
        }
    }

    private static void assertQuads(List<BakedQuad> expected, List<BakedQuad> quads, String what) {
        assertEquals(expected.size(), quads.size(), what);
        for (int i = 0; i < quads.size(); i++) {
            BakedQuad a = expected.get(i), b = quads.get(i);
            assertSame(a.getFormat(), b.getFormat(), what);
            assertSame(a.getSprite(), b.getSprite(), what);
            assertEquals(a.getTintIndex(), b.getTintIndex(), what);
            int normal = a.getFormat().hasNormal() ? a.getFormat().getNormalOffset() / 4 : -1;
            for (int k = 0; k < a.getVertexData().length; k++) {
                if (k % 7 == normal) {
                    for (int shift = 0; shift < 24; shift += 8) {
                        // a normal worked out from turned corners may round by one step
                        assertEquals(
                                (byte) (a.getVertexData()[k] >> shift),
                                (byte) (b.getVertexData()[k] >> shift),
                                1,
                                what);
                    }
                } else {
                    assertEquals(a.getVertexData()[k], b.getVertexData()[k], what + " quad " + i + " word " + k);
                }
            }
            assertOutward(b, what);
        }
    }

    /** The corners' order, the packed normal and the lit side all point out of the same face. */
    static void assertOutward(BakedQuad quad, String what) {
        float[][] at = positions(quad);
        float[] u = {at[2][0] - at[0][0], at[2][1] - at[0][1], at[2][2] - at[0][2]};
        float[] v = {at[3][0] - at[1][0], at[3][1] - at[1][1], at[3][2] - at[1][2]};
        double[] out = {u[1] * v[2] - u[2] * v[1], u[2] * v[0] - u[0] * v[2], u[0] * v[1] - u[1] * v[0]};
        EnumFacing face = quad.getFace();
        double toward = out[0] * face.getXOffset() + out[1] * face.getYOffset() + out[2] * face.getZOffset();
        double most = Math.max(Math.abs(out[0]), Math.max(Math.abs(out[1]), Math.abs(out[2])));
        assertEquals(most, toward, 1e-9, what);
        if (quad.getFormat().hasNormal()) {
            int packed = quad.getVertexData()[quad.getFormat().getNormalOffset() / 4];
            double along = out[0] * (byte) packed + out[1] * (byte) (packed >> 8) + out[2] * (byte) (packed >> 16);
            assertTrue(along > 0, what);
        }
    }

    static float[][] positions(BakedQuad quad) {
        float[][] at = new float[4][3];
        for (int i = 0; i < 4; i++) {
            for (int k = 0; k < 3; k++) at[i][k] = Float.intBitsToFloat(quad.getVertexData()[i * 7 + k]);
        }
        return at;
    }

    /**
     * The format's own face in all 48 ways: the corners where its table puts them, in the order it gives, each with the
     * place on the sprite it was written with.
     */
    @Test
    void aFaceStandsAsTheTableOfTurnsSays() {
        JsonObject turns = MultimeshSamples.json("turns.json");
        JsonArray corners = turns.getAsJsonObject("handed").getAsJsonArray("corners");
        int[][] places = {{0, 1024}, {1024, 1024}, {1024, 256}, {128, 0}};
        List<MultimeshFace.Corner> face = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            JsonArray at = corners.get(i).getAsJsonArray();
            face.add(new MultimeshFace.Corner(
                    at.get(0).getAsInt(), at.get(1).getAsInt(), at.get(2).getAsInt(), places[i][0], places[i][1]));
        }
        BlockPos cell = new BlockPos(1, 3, 2);
        MultimeshFile model = new MultimeshFile(
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                Map.of("m", material("mm:a", LookSink.Surface.PLAIN, null, MultimeshMaterial.Layer.SOLID)),
                Map.of(
                        "p",
                        new MultimeshPiece(
                                Map.of(MultimeshPiece.CellKind.SLICE, List.of(cell)),
                                List.of(new MultimeshGroup(
                                        cell, null, Map.of("m", List.of(new MultimeshFace(face, null))))),
                                List.of(),
                                List.of())),
                List.of());
        MultimeshCatalog catalog = bake(model, EmissivePolicy.PLAIN);
        MultimeshCatalog.Part part = parts(catalog).getFirst();
        TextureAtlasSprite sprite = SPRITES.get("mm:a");

        int ways = 0;
        for (Stand stand : turns()) {
            for (JsonElement element : turns.getAsJsonArray("cases")) {
                JsonObject expected = element.getAsJsonObject();
                if (!expected.get("front").equals(stand.row().get("front"))
                        || !expected.get("up").equals(stand.row().get("up"))
                        || expected.get("mirrored").getAsBoolean() != stand.flipped()) continue;
                ways++;
                BakedQuad quad =
                        catalog.quads(part, stand.turn(), null, part.layer()).getFirst();
                JsonArray at = expected.getAsJsonObject("handed").getAsJsonArray("corners");
                float[][] positions = positions(quad);
                for (int i = 0; i < 4; i++) {
                    for (int k = 0; k < 3; k++) {
                        assertEquals(
                                at.get(i).getAsJsonArray().get(k).getAsInt(),
                                positions[i][k] * 1024,
                                expected.toString());
                    }
                    int written = stand.flipped() && i != 0 ? 4 - i : i;
                    assertEquals(
                            sprite.getInterpolatedU(places[written][0] / 64.0),
                            Float.intBitsToFloat(quad.getVertexData()[i * 7 + 4]),
                            expected.toString());
                    assertEquals(
                            sprite.getInterpolatedV(places[written][1] / 64.0),
                            Float.intBitsToFloat(quad.getVertexData()[i * 7 + 5]),
                            expected.toString());
                }
                assertOutward(quad, expected.toString());
            }
        }
        assertEquals(48, ways);
    }

    static MultimeshMaterial material(
            String sprite, LookSink.Surface role, Integer tint, MultimeshMaterial.Layer layer) {
        return new MultimeshMaterial(sprite, role, tint, layer, null);
    }

    @Test
    void layersTintsAndGlowAreThoseOfTheMeshMachines() {
        String face = "[[0,0,0,0,0],[0,1024,0,0,1024],[1024,1024,0,1024,1024],[1024,0,0,1024,0]]";
        MultimeshFile model = MultimeshReader.parse(("{\"format\": \"orthrus:multimesh/1\", \"front\": \"north\","
                        + " \"names\": {\"values\": [], \"places\": [], \"classes\": [], \"tanks\": [],"
                        + " \"points\": []}, \"materials\": {"
                        + " \"a\": {\"sprite\": \"mm:a\", \"role\": \"paint\", \"tint\": \"#102030\"},"
                        + " \"b\": {\"sprite\": \"mm:b\", \"role\": \"glow\"}},"
                        + " \"pieces\": {\"p\": {\"cells\": {\"own\": [[0,0,0]], \"slice\": [[1,0,0]]},"
                        + " \"body\": [{\"cell\": [1,0,0], \"faces\": {\"a\": [" + face + "], \"b\": [" + face
                        + "]}}], \"moving\": [], \"points\": []}},"
                        + " \"sizes\": [{\"count\": [0,0], \"pieces\": [\"p\"]}]}")
                .getBytes(StandardCharsets.UTF_8));
        MultimeshCatalog plain = bake(model, EmissivePolicy.PLAIN);
        List<MultimeshCatalog.Part> parts = parts(plain);
        assertEquals(
                List.of(PartLayer.game(GameLayer.SOLID), PartLayer.game(GameLayer.CUTOUT_MIPPED)),
                parts.stream().map(MultimeshCatalog.Part::layer).toList());
        BakedQuad painted = quads(plain, parts.get(0), UNTURNED).getFirst();
        assertEquals(LookSink.PAINT_TINT, painted.getTintIndex());
        // the packed colour has red in its lowest byte
        assertEquals(0xFF302010, painted.getVertexData()[3]);
        assertEquals(-1, quads(plain, parts.get(1), UNTURNED).getFirst().getTintIndex());

        MultimeshCatalog fallback = bake(model, EmissivePolicy.FALLBACK);
        MultimeshCatalog.Part glow = parts(fallback).get(1);
        assertEquals(PartLayer.game(GameLayer.CUTOUT), glow.layer());
        int light = LightFloor.MAX_LEVEL << 4;
        assertEquals(
                light | light << 16, quads(fallback, glow, UNTURNED).getFirst().getVertexData()[6]);
    }

    @Test
    void fluidAndStateFacesKeepTheirTankAndLight() {
        MultimeshCatalog tank = bake(parse("accepted/tank.json"), EmissivePolicy.PLAIN);
        List<MultimeshCatalog.Part> fluid =
                parts(tank).stream().filter(part -> part.tank() != null).toList();
        assertFalse(fluid.isEmpty());
        for (MultimeshCatalog.Part part : fluid) {
            assertEquals("input", part.tank());
            assertEquals(PartLayer.game(GameLayer.TRANSLUCENT), part.layer());
            assertSame(STAND_IN, quads(tank, part, UNTURNED).getFirst().getSprite());
        }

        MultimeshCatalog lamp = bake(parse("accepted/lamp.json"), EmissivePolicy.PLAIN);
        int states = 0;
        for (String name : lamp.model().pieces().keySet()) {
            for (MultimeshCatalog.Group group : lamp.piece(name).states()) {
                for (MultimeshCatalog.Part part : group.parts()) {
                    states++;
                    assertEquals(
                            quads(lamp, part, UNTURNED).size(), part.lights().size());
                    part.lights().forEach(Assertions::assertNotNull);
                }
            }
        }
        assertTrue(states > 0);
    }

    @Test
    void parallelReadsReturnTheSameQuads() throws Exception {
        MultimeshCatalog catalog = bake(parse("accepted/limit-part.json"), EmissivePolicy.PLAIN);
        List<MultimeshCatalog.Part> parts = parts(catalog);
        List<Stand> stands = turns();
        CountDownLatch start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(8)) {
            List<Future<List<List<BakedQuad>>>> reads = new ArrayList<>();
            for (int thread = 0; thread < 8; thread++) {
                reads.add(pool.submit(() -> {
                    start.await();
                    List<List<BakedQuad>> read = new ArrayList<>();
                    for (Stand stand : stands) {
                        for (MultimeshCatalog.Part part : parts) read.add(quads(catalog, part, stand.turn()));
                    }
                    return read;
                }));
            }
            start.countDown();
            List<List<BakedQuad>> first = reads.getFirst().get();
            for (Future<List<List<BakedQuad>>> read : reads) {
                for (int i = 0; i < first.size(); i++)
                    assertSame(first.get(i), read.get().get(i));
            }
        }
    }

    @Test
    void aBadFileFailsAloneAndANewBakeDropsTheOldCache() {
        ResourceLocation good = new ResourceLocation("mm:good");
        ResourceLocation broken = new ResourceLocation("mm:broken");
        ResourceLocation untextured = new ResourceLocation("mm:untextured");
        ResourceLocation unstitched = new ResourceLocation("mm:unstitched");
        ResourceLocation unbakeable = new ResourceLocation("mm:unbakeable");
        ResourceLocation absent = new ResourceLocation("mm:absent");
        for (ResourceLocation model : Arrays.asList(broken, untextured, unstitched, unbakeable, absent, good)) {
            Multimeshes.declare(model);
        }
        String tank = new String(MultimeshSamples.bytes("accepted/tank.json"), StandardCharsets.UTF_8);
        Map<String, String> files = new HashMap<>();
        files.put("mm:multimeshes/good.json", tank);
        files.put("mm:multimeshes/broken.json", "{");
        files.put("mm:multimeshes/untextured.json", tank.replace("example:blocks/steel", "mm:nowhere"));
        files.put("mm:multimeshes/unstitched.json", tank.replace("example:blocks/steel", "mm:torn"));
        files.put("mm:multimeshes/unbakeable.json", tank.replace("example:blocks/steel", "mm:odd"));
        files.put("example:textures/blocks/steel.png", "");
        files.put("mm:textures/torn.png", "");
        files.put("mm:textures/odd.png", "");

        Multimeshes.load(TestMeshes.pack(files));
        Multimeshes.keepStitched(sprite -> !sprite.equals("mm:torn"));
        assertEquals(java.util.Set.of("example:blocks/steel", "mm:odd"), Multimeshes.sprites());
        Runnable bake = () -> Multimeshes.bake(
                EmissivePolicy.PLAIN,
                id -> id.equals("mm:odd") ? null : SPRITES.computeIfAbsent(id, name -> new Sprite(name, 160)),
                STAND_IN,
                new Object(),
                Map.of(),
                () -> {});
        bake.run();

        for (ResourceLocation model : List.of(broken, untextured, unstitched, unbakeable, absent)) {
            assertNull(Multimeshes.catalog(model), model.toString());
        }
        MultimeshCatalog old = Multimeshes.catalog(good);
        assertNotNull(old);
        MultimeshTurn turn = turns().get(30).turn();
        MultimeshCatalog.Part part = parts(old).getFirst();
        List<BakedQuad> quads = quads(old, part, turn);

        bake.run();
        MultimeshCatalog fresh = Multimeshes.catalog(good);
        assertNotSame(old, fresh);
        assertNotSame(quads, quads(fresh, parts(fresh).getFirst(), turn));
        assertSame(quads, quads(old, part, turn));
        assertThrows(IllegalArgumentException.class, () -> quads(fresh, part, turn));

        Multimeshes.load(TestMeshes.pack(Map.of()));
        bake.run();
        assertNull(Multimeshes.catalog(good));
    }

    @Test
    void theMachinesOfOneBlockDrawTheQuadsTheyDrew() {
        Meshes.load(TestMeshes.classpath());
        TestMeshes.bake();
        try {
            LookCatalog.Baked baked = LookCatalog.baked();
            List<List<BakedQuad>> before = new ArrayList<>();
            for (int part = 0; part < baked.parts().size(); part++) {
                before.add(baked.catalog().quads(part));
            }
            bake(parse("accepted/vessel.json"), EmissivePolicy.PLAIN);
            assertSame(baked, LookCatalog.baked());
            for (int part = 0; part < before.size(); part++) {
                assertSame(before.get(part), baked.catalog().quads(part));
            }
        } finally {
            TestMeshes.unbake();
        }
    }

    /** A casing face of half a cell's depth that points east, so that the model draws it and no block does. */
    private static MultimeshFile casingFace() {
        BlockPos cell = new BlockPos(1, 0, 0);
        List<MultimeshFace.Corner> corners = List.of(
                new MultimeshFace.Corner(512, 0, 1024, 0, 1024),
                new MultimeshFace.Corner(512, 0, 0, 1024, 1024),
                new MultimeshFace.Corner(512, 1024, 0, 1024, 0),
                new MultimeshFace.Corner(512, 1024, 1024, 0, 0));
        return new MultimeshFile(
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                Map.of("m", material("@casing", LookSink.Surface.PLAIN, null, MultimeshMaterial.Layer.SOLID)),
                Map.of(
                        "p",
                        new MultimeshPiece(
                                Map.of(MultimeshPiece.CellKind.SLICE, List.of(cell)),
                                List.of(new MultimeshGroup(
                                        cell, null, Map.of("m", List.of(new MultimeshFace(corners, null))))),
                                List.of(),
                                List.of())),
                List.of());
    }

    private static MultimeshCatalog.Look look(String sprite, PartLayer layer, int tint, int light) {
        return new MultimeshCatalog.Look(new Sprite(sprite, 0), layer, tint, light, light == 0);
    }

    private static List<String> sprites(List<BakedQuad> quads) {
        return quads.stream().map(quad -> quad.getSprite().getIconName()).toList();
    }

    @Test
    void aCasingFaceKeepsEveryLookOfItsSide() {
        MultimeshCatalog catalog = bake(casingFace(), EmissivePolicy.PLAIN);
        MultimeshCatalog.Part part = parts(catalog).getFirst();
        List<MultimeshCatalog.Look> east = List.of(
                look("base", PartLayer.game(GameLayer.SOLID), 2, 0),
                look("overlay", PartLayer.game(GameLayer.CUTOUT), -1, 0),
                look("second", PartLayer.game(GameLayer.SOLID), 3, 0));
        Function<EnumFacing, List<MultimeshCatalog.Look>> looks = side -> side == EnumFacing.EAST ? east : List.of();
        MultimeshCatalog.Casing casing = MultimeshCatalog.Casing.of(side ->
                looks.apply(side).stream().map(look -> shown(side, look)).toList());
        PartLayer solid = PartLayer.game(GameLayer.SOLID);

        List<BakedQuad> below = catalog.quads(part, UNTURNED, casing, solid);
        assertEquals(List.of("base", "second"), sprites(below));
        assertEquals(List.of(2, 3), below.stream().map(BakedQuad::getTintIndex).toList());
        assertEquals(
                List.of("overlay"), sprites(catalog.quads(part, UNTURNED, casing, PartLayer.game(GameLayer.CUTOUT))));
        assertTrue(catalog.quads(part, UNTURNED, casing, PartLayer.game(GameLayer.TRANSLUCENT))
                .isEmpty());
        assertThrows(UnsupportedOperationException.class, below::clear);

        // equal looks, made anew, are one casing and one list
        MultimeshCatalog.Casing again = MultimeshCatalog.Casing.of(side -> looks.apply(side).stream()
                .map(one -> shown(
                        side,
                        new MultimeshCatalog.Look(
                                one.sprite(), one.layer(), one.tintIndex(), one.light(), one.diffuse())))
                .toList());
        assertEquals(casing, again);
        assertEquals(casing.hashCode(), again.hashCode());
        assertSame(below, catalog.quads(part, UNTURNED, again, solid));

        // turned to face north, where the casing shows nothing
        MultimeshTurn north = MultimeshTurn.of(EnumFacing.WEST, EnumFacing.NORTH, false);
        assertTrue(catalog.quads(part, north, casing, solid).isEmpty());

        // a look that differs in its tint alone is another casing
        MultimeshCatalog.Casing tinted = MultimeshCatalog.Casing.of(side ->
                List.of(shown(side, look("base", PartLayer.game(GameLayer.SOLID), 5, 0))));
        MultimeshCatalog.Casing untinted = MultimeshCatalog.Casing.of(side ->
                List.of(shown(side, look("base", PartLayer.game(GameLayer.SOLID), -1, 0))));
        assertNotEquals(tinted, untinted);
    }

    @Test
    void aLitLookIsDrawnWhereItSaysWhateverTheEmissiveSetting() {
        TestRenderHost host = new TestRenderHost();
        EmissiveLayer.init();
        boolean setting = ConfigHolder.client.machinesEmissiveTextures;
        try {
            assertNotNull(EmissiveLayer.declaredLayer());
            PartLayer cutout = PartLayer.game(GameLayer.CUTOUT);
            PartLayer bloom = PartLayer.declared(LookSink.BLOOM);
            MultimeshCatalog.Casing casing = MultimeshCatalog.Casing.of(side ->
                    List.of(shown(side, look("flat", cutout, -1, 9)), shown(side, look("bright", bloom, -1, 15))));
            for (boolean emissive : new boolean[] {true, false}) {
                ConfigHolder.client.machinesEmissiveTextures = emissive;
                MultimeshCatalog catalog = bake(casingFace(), LookCatalog.policy());
                MultimeshCatalog.Part part = parts(catalog).getFirst();
                for (MultimeshCatalog.Look look : casing.on(EnumFacing.EAST)) {
                    List<BakedQuad> lit = catalog.quads(part, UNTURNED, casing, look.layer());
                    assertEquals(List.of(look.sprite().getIconName()), sprites(lit), "emissive " + emissive);
                    BakedQuad quad = lit.getFirst();
                    assertSame(DefaultVertexFormats.BLOCK, quad.getFormat());
                    assertFalse(quad.shouldApplyDiffuseLighting());
                    for (int v = 0; v < 4; v++) {
                        assertEquals(look.light() << 4 | look.light() << 20, quad.getVertexData()[v * 7 + 6]);
                    }
                    assertEquals(look.sprite().getMinU(), Float.intBitsToFloat(quad.getVertexData()[4]), 1e-6F);
                    assertEquals(look.sprite().getMaxV(), Float.intBitsToFloat(quad.getVertexData()[5]), 1e-6F);
                }
                assertTrue(catalog.quads(part, UNTURNED, casing, PartLayer.game(GameLayer.SOLID))
                        .isEmpty());
            }
        } finally {
            ConfigHolder.client.machinesEmissiveTextures = setting;
            EmissiveLayer.retire();
            host.close();
        }
    }

    @Test
    void aPackThatFailsItsOwnWayCostsOneModel() {
        ResourceLocation fine = new ResourceLocation("mm:fine");
        ResourceLocation failing = new ResourceLocation("mm:failing");
        Multimeshes.declare(failing);
        Multimeshes.declare(fine);
        String tank = new String(MultimeshSamples.bytes("accepted/tank.json"), StandardCharsets.UTF_8);
        Meshes.Source pack = TestMeshes.pack(Map.of(
                "mm:multimeshes/fine.json",
                tank,
                "mm:multimeshes/failing.json",
                tank.replace("example:blocks/steel", "mm:boom"),
                "example:textures/blocks/steel.png",
                ""));
        Multimeshes.load(file -> {
            if (file.getPath().endsWith("boom.png")) throw new IllegalStateException("the pack is closed");
            return pack.open(file);
        });
        Multimeshes.bake(EmissivePolicy.PLAIN, id -> new Sprite(id, 160), STAND_IN, new Object(), Map.of(), () -> {});
        assertNotNull(Multimeshes.catalog(fine));
        assertNull(Multimeshes.catalog(failing));
    }

    @Test
    void aBakeThatMadeNothingIsStillBakedAgain() {
        Multimeshes.load(TestMeshes.pack(Map.of()));
        Multimeshes.bake(EmissivePolicy.PLAIN, id -> STAND_IN, STAND_IN, new Object(), Map.of(), () -> {});
        int[] runs = new int[1];
        Multimeshes.refresh(() -> runs[0]++);
        assertEquals(1, runs[0]);
    }

    private static final Map<Character, int[]> AXES = Map.of(
            'W', new int[] {-1, 0, 0},
            'E', new int[] {1, 0, 0},
            'D', new int[] {0, -1, 0},
            'U', new int[] {0, 1, 0},
            'N', new int[] {0, 0, -1},
            'S', new int[] {0, 0, 1});

    /**
     * Every sample in every stand, held against the numbers of its file and the letters of the table of turns alone. The
     * casing sprites differ in size, one of them the atlas's missing sprite.
     */
    @Test
    void everySampleInEveryStandHasTheCornersOfItsFile() {
        int[] sizes = {8, 16, 32, 64, 128, 16};
        MultimeshCatalog.Casing casing = plain(side -> new Sprite(
                side.getIndex() == 5 ? "missingno" : "casing_" + side,
                side.getIndex() == 4 ? 0 : 128,
                sizes[side.getIndex()]));
        for (String file : accepted()) {
            JsonObject raw = MultimeshSamples.json(file);
            for (Stand stand : turns()) {
                MultimeshCatalog catalog = bake(parse(file), EmissivePolicy.FALLBACK);
                String letters =
                        stand.row().get(stand.flipped() ? "mirrored" : "plain").getAsString();
                for (Map.Entry<String, JsonElement> piece :
                        raw.getAsJsonObject("pieces").entrySet()) {
                    assertEquals(
                            expected(raw, piece.getValue().getAsJsonObject(), letters, stand.flipped()),
                            actual(catalog, catalog.piece(piece.getKey()), stand.turn(), casing),
                            file + " " + piece.getKey() + " " + stand.row() + " " + stand.flipped());
                }
            }
        }
    }

    /** The quads a piece's file asks for, one line each, sorted. */
    private static List<String> expected(JsonObject raw, JsonObject piece, String letters, boolean mirrored) {
        List<String> lines = new ArrayList<>();
        int states = 0;
        for (JsonElement element : piece.getAsJsonArray("body")) {
            JsonObject group = element.getAsJsonObject();
            boolean state = group.has("when") && group.getAsJsonObject("when").has("state");
            String where;
            if (state) {
                where = "state " + states++;
            } else {
                JsonArray cell = group.getAsJsonArray("cell");
                where = "cell "
                        + new BlockPos(
                                cell.get(0).getAsInt(),
                                cell.get(1).getAsInt(),
                                cell.get(2).getAsInt());
            }
            expected(lines, raw, group, where, !state, letters, mirrored);
        }
        JsonArray moving = piece.getAsJsonArray("moving");
        for (int i = 0; i < moving.size(); i++) {
            JsonArray groups = moving.get(i).getAsJsonObject().getAsJsonArray("groups");
            for (int j = 0; j < groups.size(); j++) {
                JsonObject group = groups.get(j).getAsJsonObject();
                expected(lines, raw, group, "moving " + i + " " + j, false, letters, mirrored);
            }
        }
        Collections.sort(lines);
        return lines;
    }

    private static void expected(
            List<String> lines,
            JsonObject raw,
            JsonObject group,
            String where,
            boolean slice,
            String letters,
            boolean mirrored) {
        group.getAsJsonObject("faces").entrySet().forEach(entry -> {
            JsonObject material = raw.getAsJsonObject("materials").getAsJsonObject(entry.getKey());
            String sprite = material.get("sprite").getAsString();
            String role = material.get("role").getAsString();
            boolean casing = sprite.equals("@casing");
            boolean glows = role.equals("glow");
            String layer = glows
                    ? "cutout"
                    : sprite.equals("@fluid")
                            ? "translucent"
                            : material.has("layer") ? material.get("layer").getAsString() : "solid";
            int tint = material.has("tint")
                    ? Integer.parseInt(material.get("tint").getAsString().substring(1), 16)
                    : 0xFFFFFF;
            for (JsonElement element : entry.getValue().getAsJsonArray()) {
                int[][] corners = new int[4][5];
                for (int i = 0; i < 4; i++) {
                    JsonArray corner = element.getAsJsonArray().get(i).getAsJsonArray();
                    for (int k = 0; k < 5; k++) corners[i][k] = corner.get(k).getAsInt();
                }
                if (slice && casing && wholeSide(corners)) continue;
                boolean loose = slice && casing && onSide(corners);
                StringBuilder line = new StringBuilder(where)
                        .append(' ')
                        .append(casing ? "@casing" : sprite.equals("@fluid") ? "stand_in" : sprite)
                        .append(' ')
                        .append(layer)
                        .append(role.equals("paint") ? " tint 0" : " tint -1")
                        .append(" colour ")
                        .append(tint)
                        .append(glows ? " lit" : " unlit");
                for (int i = 0; i < 4; i++) {
                    int[] corner = corners[mirrored && i != 0 ? 4 - i : i];
                    for (int axis = 0; axis < 3; axis++) {
                        int at = 512;
                        for (int k = 0; k < 3; k++) at += (corner[k] - 512) * AXES.get(letters.charAt(k))[axis];
                        line.append(' ').append(at);
                    }
                    line.append(loose ? " as loose" : " " + corner[3] + " " + corner[4]);
                }
                lines.add(line.toString());
            }
        });
    }

    /** Whether a face is a whole side of its cell, seen from outside: the block that stands there draws it. */
    private static boolean wholeSide(int[][] corners) {
        for (int axis = 0; axis < 3; axis++) {
            int plane = corners[0][axis];
            if (plane != 0 && plane != 1024) continue;
            int a = (axis + 1) % 3, b = (axis + 2) % 3;
            Set<Integer> found = new HashSet<>();
            for (int[] corner : corners) {
                if (corner[axis] == plane
                        && (corner[a] == 0 || corner[a] == 1024)
                        && (corner[b] == 0 || corner[b] == 1024)) {
                    found.add(corner[a] * 2 + corner[b]);
                }
            }
            // the turn of the first three corners, seen along the axis
            long turn = (long) (corners[1][a] - corners[0][a]) * (corners[2][b] - corners[0][b])
                    - (long) (corners[1][b] - corners[0][b]) * (corners[2][a] - corners[0][a]);
            if (found.size() == 4 && turn * (plane == 0 ? -1 : 1) > 0) return true;
        }
        return false;
    }

    /** Whether a face lies on a side of its cell, whole or in part, seen from outside. */
    private static boolean onSide(int[][] corners) {
        for (int axis = 0; axis < 3; axis++) {
            int plane = corners[0][axis];
            if (plane != 0 && plane != 1024) continue;
            int a = (axis + 1) % 3, b = (axis + 2) % 3;
            boolean on = true;
            long twice = 0;
            for (int i = 0; i < 4; i++) {
                int[] corner = corners[i], next = corners[(i + 1) % 4];
                on &= corner[axis] == plane;
                on &= Math.min(corner[a], corner[b]) >= 0 && Math.max(corner[a], corner[b]) <= 1024;
                twice += (long) corner[a] * next[b] - (long) corner[b] * next[a];
            }
            if (on && twice * (plane == 0 ? -1 : 1) > 0) return true;
        }
        return false;
    }

    /** The quads a catalog draws for a piece, written as {@link #expected} writes them. */
    private static List<String> actual(
            MultimeshCatalog catalog,
            MultimeshCatalog.Piece piece,
            MultimeshTurn turn,
            MultimeshCatalog.Casing casing) {
        List<String> lines = new ArrayList<>();
        piece.slices()
                .forEach((cell, groups) ->
                        groups.forEach(group -> actual(lines, catalog, group, "cell " + cell, turn, casing)));
        for (int i = 0; i < piece.states().size(); i++) {
            actual(lines, catalog, piece.states().get(i), "state " + i, turn, casing);
        }
        for (int i = 0; i < piece.moving().size(); i++) {
            List<MultimeshCatalog.Group> groups = piece.moving().get(i).groups();
            for (int j = 0; j < groups.size(); j++) {
                actual(lines, catalog, groups.get(j), "moving " + i + " " + j, turn, casing);
            }
        }
        Collections.sort(lines);
        return lines;
    }

    private static void actual(
            List<String> lines,
            MultimeshCatalog catalog,
            MultimeshCatalog.Group group,
            String where,
            MultimeshTurn turn,
            MultimeshCatalog.Casing casing) {
        for (MultimeshCatalog.Part part : group.parts()) {
            for (BakedQuad quad : catalog.quads(part, turn, casing, part.layer())) {
                TextureAtlasSprite sprite = quad.getSprite();
                if (part.casing()) {
                    assertSame(casing.on(quad.getFace()).getFirst().sprite(), sprite, where);
                }
                assertOutward(quad, where);
                boolean lit = quad.getFormat() == DefaultVertexFormats.BLOCK;
                String layer = part.layer().equals(PartLayer.game(GameLayer.SOLID))
                        ? "solid"
                        : part.layer().equals(PartLayer.game(GameLayer.TRANSLUCENT)) ? "translucent" : "cutout";
                int packed = quad.getVertexData()[3];
                int colour = (packed & 0xFF) << 16 | (packed & 0xFF00) | (packed >> 16 & 0xFF);
                StringBuilder line = new StringBuilder(where)
                        .append(' ')
                        .append(part.casing() ? "@casing" : sprite.getIconName())
                        .append(' ')
                        .append(layer)
                        .append(" tint ")
                        .append(quad.getTintIndex())
                        .append(" colour ")
                        .append(colour)
                        .append(lit ? " lit" : " unlit");
                int[][] corners = new int[4][3];
                for (int i = 0; i < 4; i++) {
                    for (int k = 0; k < 3; k++) corners[i][k] = Math.round(positions(quad)[i][k] * 1024);
                }
                boolean loose = part.casing() && where.startsWith("cell") && onSide(corners);
                if (loose) MultimeshBorderFacesTest.assertShows(List.of(loose(quad.getFace(), sprite)), quad, where);
                for (int i = 0; i < 4; i++) {
                    for (int k = 0; k < 3; k++) {
                        float at = Float.intBitsToFloat(quad.getVertexData()[i * 7 + k]) * 1024;
                        assertEquals(Math.round(at), at, where);
                        line.append(' ').append(Math.round(at));
                    }
                    if (loose) {
                        line.append(" as loose");
                        continue;
                    }
                    float u = Float.intBitsToFloat(quad.getVertexData()[i * 7 + 4]);
                    float v = Float.intBitsToFloat(quad.getVertexData()[i * 7 + 5]);
                    line.append(' ')
                            .append(Math.round((u - sprite.getMinU()) / (sprite.getMaxU() - sprite.getMinU()) * 1024))
                            .append(' ')
                            .append(Math.round((v - sprite.getMinV()) / (sprite.getMaxV() - sprite.getMinV()) * 1024));
                }
                lines.add(line.toString());
            }
        }
    }
}
