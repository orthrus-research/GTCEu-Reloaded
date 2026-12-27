package gregtech.client.renderer.look;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import gregtech.Bootstrap;
import gregtech.api.block.IMultimeshBlock;
import gregtech.api.block.MultimeshSlice;
import gregtech.api.block.MultimeshSlices;
import gregtech.api.block.VariantBlock;
import gregtech.common.blocks.BlockGlassCasing;
import gregtech.common.blocks.MetaBlocks;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.init.Blocks;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraftforge.client.ForgeHooksClient;
import net.minecraftforge.common.property.IExtendedBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Blocks draw the cells of held machines, and are what they were everywhere else. */
class MultimeshCellsTest {

    private static final ResourceLocation CASING = new ResourceLocation("example", "casing");
    private static final ResourceLocation LAMP = new ResourceLocation("example", "lamp");
    private static final ResourceLocation DECK = new ResourceLocation("example", "deck");

    private static final IBlockAccess OWN = view();
    private static final IBlockAccess FOREIGN = view();
    private static final BlockPos CONTROLLER = new BlockPos(5, 5, 5);

    private static VariantBlock<?> block;
    private static IBlockState casing;

    private final Map<ResourceLocation, MultimeshCatalog> catalogs = new HashMap<>();
    private final Game game = new Game();
    private final MultimeshCells cells = new MultimeshCells(game, () -> catalogs);

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
        TestMeshes.turnOn();
        block = MetaBlocks.METAL_CASING;
        casing = block.getDefaultState();
    }

    @BeforeEach
    void load() {
        catalogs.put(CASING, bake("accepted/casing.json"));
        cells.expand();
        MultimeshSlices.use(cells);
    }

    @AfterEach
    void unload() {
        MultimeshSlices.use(null);
        ForgeHooksClient.setRenderLayer(null);
    }

    private static MultimeshCatalog bake(String file) {
        return bake(MultimeshSamples.bytes(file));
    }

    private static MultimeshCatalog bake(byte[] model) {
        return MultimeshCatalog.bake(
                MultimeshReader.parse(model),
                EmissivePolicy.PLAIN,
                MultimeshTestSprite::new,
                new MultimeshTestSprite("stand_in"),
                new Object(),
                Map.of(),
                () -> {});
    }

    private static MultimeshHold hold(ResourceLocation model, EnumFacing front) {
        return new MultimeshHold(CONTROLLER, front, EnumFacing.NORTH, false, model, 1, Map.of());
    }

    /** Where the one slice of the small samples is for a front. */
    private static BlockPos slice(EnumFacing front) {
        return CONTROLLER.add(MultimeshTurn.of(front, EnumFacing.NORTH, false).vector(new BlockPos(1, 0, 0)));
    }

    private MultimeshSlice at(BlockPos pos) {
        return cells.at(OWN, pos, casing);
    }

    @Test
    void aHoldIsReplacedAsAWhole() {
        cells.hold(1, hold(CASING, EnumFacing.NORTH));
        assertNotNull(at(slice(EnumFacing.NORTH)));
        assertNull(at(CONTROLLER), "the controller draws itself");
        game.rebuilt.clear();

        cells.hold(1, hold(CASING, EnumFacing.NORTH));
        assertEquals(List.of(), game.rebuilt, "the same again changes nothing");

        cells.hold(1, hold(CASING, EnumFacing.SOUTH));
        assertNull(at(slice(EnumFacing.NORTH)));
        assertNotNull(at(slice(EnumFacing.SOUTH)));
        assertEquals(new HashSet<>(game.rebuilt).size(), game.rebuilt.size(), "each section once");
        assertTrue(game.rebuilt.contains(new BlockPos(0, 0, 0)));

        cells.release(1);
        assertNull(at(slice(EnumFacing.SOUTH)));
    }

    @Test
    void aChangeAtABorderReachesTheNeighbours() {
        BlockPos corner = new BlockPos(15, 16, 7);
        BlockPos controller = corner.subtract(slice(EnumFacing.NORTH).subtract(CONTROLLER));
        cells.hold(1, new MultimeshHold(controller, EnumFacing.NORTH, EnumFacing.NORTH, false, CASING, 1, Map.of()));
        assertEquals(
                Set.of(new BlockPos(0, 0, 0), new BlockPos(1, 0, 0), new BlockPos(0, 1, 0), new BlockPos(1, 1, 0)),
                Set.copyOf(game.rebuilt));
        assertEquals(4, game.rebuilt.size());
    }

    @Test
    void aLateReleaseIsHarmless() {
        cells.hold(1, hold(CASING, EnumFacing.NORTH));
        cells.release(1);
        cells.hold(2, hold(CASING, EnumFacing.NORTH));
        game.rebuilt.clear();
        cells.release(1);
        cells.release(7);
        assertNotNull(at(slice(EnumFacing.NORTH)));
        assertEquals(List.of(), game.rebuilt);
    }

    @Test
    void theLowerIdHasASharedBlock() {
        catalogs.put(LAMP, bake("accepted/lamp.json"));
        cells.expand();
        BlockPos shared = slice(EnumFacing.NORTH);
        cells.hold(9, hold(LAMP, EnumFacing.NORTH));
        assertEquals(LAMP, ((MultimeshCell) at(shared)).model);
        cells.hold(3, hold(CASING, EnumFacing.NORTH));
        assertEquals(CASING, ((MultimeshCell) at(shared)).model);
        cells.hold(12, hold(LAMP, EnumFacing.NORTH));
        assertEquals(CASING, ((MultimeshCell) at(shared)).model);
        cells.release(3);
        assertEquals(LAMP, ((MultimeshCell) at(shared)).model);
    }

    @Test
    void onlyTheClientsOwnWorldHasSlices() {
        cells.hold(1, hold(CASING, EnumFacing.NORTH));
        assertNull(cells.at(FOREIGN, slice(EnumFacing.NORTH), casing));
        cells.forget();
        assertNull(at(slice(EnumFacing.NORTH)));
    }

    @Test
    void aBlockThatCannotDrawKeepsItsCube() {
        cells.hold(1, hold(CASING, EnumFacing.NORTH));
        assertNull(cells.at(OWN, slice(EnumFacing.NORTH), Blocks.GLASS.getDefaultState()));
        assertNotNull(at(slice(EnumFacing.NORTH)), "asked again for a block that can");
    }

    @Test
    void aCellIsLoggedOnceAndNotWhileItIsEmpty() {
        game.present = Blocks.AIR.getDefaultState();
        cells.hold(1, hold(CASING, EnumFacing.NORTH));
        assertEquals(0, cells.refusals());
        game.present = Blocks.GLASS.getDefaultState();
        cells.hold(1, hold(CASING, EnumFacing.EAST));
        cells.hold(2, hold(CASING, EnumFacing.EAST));
        assertEquals(1, cells.refusals());
    }

    @Test
    void aHatchInAWallIsNoRefusalAndAForeignBlockIs() {
        game.present = Blocks.GLASS.getDefaultState();
        game.hatch = true;
        cells.hold(1, hold(CASING, EnumFacing.NORTH));
        assertEquals(0, cells.refusals());
        game.hatch = false;
        cells.hold(1, hold(CASING, EnumFacing.EAST));
        assertEquals(1, cells.refusals());
    }

    @Test
    void aMachineBlockIsLookedAtOnceItHasSaidWhatItIs() {
        game.present = Blocks.GLASS.getDefaultState();
        game.arriving = true;
        cells.hold(1, hold(CASING, EnumFacing.NORTH));
        cells.lookAgain();
        assertEquals(0, cells.refusals(), "nobody knows what it is");

        game.arriving = false;
        cells.lookAgain();
        assertEquals(1, cells.refusals(), "it has come, and is a wrong block");
        cells.lookAgain();
        assertEquals(1, cells.refusals());
    }

    @Test
    void aHatchThatComesLateIsNoRefusal() {
        game.present = Blocks.GLASS.getDefaultState();
        game.arriving = true;
        cells.hold(1, hold(CASING, EnumFacing.NORTH));
        game.arriving = false;
        game.hatch = true;
        cells.lookAgain();
        assertEquals(0, cells.refusals());

        // it was looked at, and is no longer waited for
        game.hatch = false;
        cells.lookAgain();
        assertEquals(0, cells.refusals());
    }

    @Test
    void aMachineBlockOfAReleasedOrForgottenHoldIsNotWaitedFor() {
        game.present = Blocks.GLASS.getDefaultState();
        game.arriving = true;
        cells.hold(1, hold(CASING, EnumFacing.NORTH));
        cells.release(1);
        cells.hold(2, hold(CASING, EnumFacing.EAST));
        cells.forget();
        game.arriving = false;
        cells.lookAgain();
        assertEquals(0, cells.refusals());
    }

    @Test
    void holdsOutliveABakeAndAMissingModel() {
        catalogs.clear();
        cells.expand();
        cells.hold(1, hold(CASING, EnumFacing.NORTH));
        assertNull(at(slice(EnumFacing.NORTH)));
        catalogs.put(CASING, bake("accepted/casing.json"));
        cells.expand();
        assertNotNull(at(slice(EnumFacing.NORTH)));
    }

    @Test
    void wholeSidesAreTheCasingsOwnLists() {
        MultimeshTestCube cube = new MultimeshTestCube();
        MultimeshCellModel model = new MultimeshCellModel(cube, state -> false);
        cells.hold(1, hold(CASING, EnumFacing.NORTH));
        IBlockState state = block.getExtendedState(casing, OWN, slice(EnumFacing.NORTH));
        assertNotNull(((IExtendedBlockState) state).getValue(IMultimeshBlock.SLICE));
        ForgeHooksClient.setRenderLayer(BlockRenderLayer.SOLID);
        for (EnumFacing side : EnumFacing.VALUES) {
            assertSame(cube.sides.get(side), model.getQuads(state, side, 0), side.getName());
            assertTrue(block.doesSideBlockRendering(state, OWN, slice(EnumFacing.NORTH), side));
        }
        List<BakedQuad> relief = model.getQuads(state, null, 0);
        assertFalse(relief.isEmpty());
        relief.forEach(quad -> assertEquals("cube", quad.getSprite().getIconName(), "the casing's own look"));
        assertSame(relief, model.getQuads(state, null, 0), "built once");
    }

    /** The model that stands behind a block is read for what a part of its side shows, turned as a pack may turn it. */
    @Test
    void partsOfASideShowTheBlocksOwnModel() {
        JsonObject file = MultimeshSamples.json("accepted/casing.json");
        file.getAsJsonObject("pieces").entrySet().forEach(piece -> {
            for (JsonElement group : piece.getValue().getAsJsonObject().getAsJsonArray("body")) {
                JsonArray faces = new JsonArray();
                faces.add(JsonParser.parseString(
                        "[[0,1024,512,9,9],[1024,1024,512,0,9],[1024,1024,0,0,0],[0,1024,0,9,0]]"));
                faces.add(JsonParser.parseString("[[0,0,0,9,9],[1024,0,0,0,9],[1024,0,512,0,0],[0,0,512,9,0]]"));
                JsonObject named = new JsonObject();
                file.getAsJsonObject("materials").entrySet().forEach(material -> {
                    if (material.getValue()
                            .getAsJsonObject()
                            .get("sprite")
                            .getAsString()
                            .equals("@casing")) named.add(material.getKey(), faces);
                });
                group.getAsJsonObject().add("faces", named);
            }
        });
        catalogs.put(CASING, bake(file.toString().getBytes(StandardCharsets.UTF_8)));
        cells.expand();
        Map<EnumFacing, List<BakedQuad>> sides = new HashMap<>();
        for (EnumFacing side : EnumFacing.VALUES) {
            float[] places = side.getIndex() % 2 == 0 ? new float[] {16, 0, 0, 16} : new float[] {0, 0, 16, 16};
            sides.put(
                    side,
                    List.of(MultimeshTestCube.quad(
                            new MultimeshTestSprite("cube"), side, 0, 16, places, side.getIndex() % 4 * 90, -1)));
        }
        MultimeshCellModel model = new MultimeshCellModel(new MultimeshTestCube(sides), state -> false);
        ForgeHooksClient.setRenderLayer(BlockRenderLayer.SOLID);
        for (EnumFacing front : EnumFacing.VALUES) {
            cells.hold(1, hold(CASING, front));
            IBlockState state = block.getExtendedState(casing, OWN, slice(front));
            List<BakedQuad> quads = model.getQuads(state, null, 0);
            assertEquals(2, quads.size());
            quads.forEach(quad -> MultimeshBorderFacesTest.assertShows(
                    sides.get(quad.getFace()), quad, front + " " + quad.getFace()));
        }
    }

    @Test
    void openSidesHideNothing() {
        catalogs.put(DECK, bake("accepted/deck.json"));
        cells.expand();
        cells.hold(1, hold(DECK, EnumFacing.NORTH));
        int open = 0;
        for (BlockPos pos : BlockPos.getAllInBox(CONTROLLER.add(-9, -9, -9), CONTROLLER.add(9, 9, 9))) {
            MultimeshSlice slice = at(pos);
            for (EnumFacing side : EnumFacing.VALUES) {
                boolean covers = slice == null || slice.covers(side);
                assertEquals(covers, block.doesSideBlockRendering(casing, OWN, pos, side));
                if (!covers) open++;
            }
        }
        assertTrue(open > 0);
    }

    /** Glass hides its side towards the same glass, but not where that glass draws a slice open towards it. */
    @Test
    void glassShowsItsSideTowardsAnOpenSide() {
        catalogs.put(DECK, bake("accepted/deck.json"));
        cells.expand();
        cells.hold(1, hold(DECK, EnumFacing.NORTH));
        BlockGlassCasing glass = (BlockGlassCasing) MetaBlocks.TRANSPARENT_CASING;
        IBlockState tempered = glass.getState(BlockGlassCasing.CasingType.TEMPERED_GLASS);
        IBlockAccess allGlass = (IBlockAccess) java.lang.reflect.Proxy.newProxyInstance(
                MultimeshCellsTest.class.getClassLoader(),
                new Class<?>[] {IBlockAccess.class},
                (proxy, method, args) -> tempered);
        game.own = allGlass;
        int open = 0;
        for (BlockPos pos : BlockPos.getAllInBox(CONTROLLER.add(-9, -9, -9), CONTROLLER.add(9, 9, 9))) {
            MultimeshSlice slice = cells.at(allGlass, pos, tempered);
            for (EnumFacing side : EnumFacing.VALUES) {
                boolean covers = slice == null || slice.covers(side);
                BlockPos neighbour = pos.offset(side);
                assertEquals(!covers, glass.shouldSideBeRendered(tempered, allGlass, neighbour, side.getOpposite()));
                if (!covers) {
                    open++;
                    MultimeshSlices.use(null);
                    assertFalse(glass.shouldSideBeRendered(tempered, allGlass, neighbour, side.getOpposite()));
                    MultimeshSlices.use(cells);
                }
            }
        }
        assertTrue(open > 0);
    }

    /** A cell that changes between closed and open alone is meshed again: another block may be accepted there. */
    @Test
    void cellsOfAnotherKindDrawDifferently() {
        cells.hold(1, hold(CASING, EnumFacing.NORTH));
        MultimeshCell cell = (MultimeshCell) at(slice(EnumFacing.NORTH));
        MultimeshCell closed = ofKind(cell, MultimeshPiece.CellKind.SLICE);
        assertTrue(closed.draws(ofKind(cell, MultimeshPiece.CellKind.SLICE)));
        assertFalse(closed.draws(ofKind(cell, MultimeshPiece.CellKind.OPEN)));
    }

    private static MultimeshCell ofKind(MultimeshCell cell, MultimeshPiece.CellKind kind) {
        return new MultimeshCell(cell.model, cell.catalog, cell.cell, cell.turn, kind, cell.parts, 0, 0);
    }

    /** With an extra layer in play, a cube is still drawn in its own layer alone. */
    @Test
    void cubesDrawNothingExtra() {
        JsonObject deck = MultimeshSamples.json("accepted/deck.json");
        deck.getAsJsonObject("materials").getAsJsonObject("steel").addProperty("layer", "cutout");
        catalogs.put(DECK, bake(deck.toString().getBytes(StandardCharsets.UTF_8)));
        cells.expand();
        assertTrue(block.canRenderInLayer(casing, BlockRenderLayer.CUTOUT_MIPPED));
        assertFalse(block.canRenderInLayer(casing, BlockRenderLayer.TRANSLUCENT));
        MultimeshTestCube cube = new MultimeshTestCube();
        MultimeshCellModel model = new MultimeshCellModel(cube, state -> false);
        IBlockState state = block.getExtendedState(casing, OWN, new BlockPos(90, 0, 90));
        for (BlockRenderLayer layer : BlockRenderLayer.values()) {
            ForgeHooksClient.setRenderLayer(layer);
            List<BakedQuad> quads = model.getQuads(state, EnumFacing.UP, 0);
            if (layer == BlockRenderLayer.CUTOUT_MIPPED) assertEquals(List.of(), quads);
            else assertSame(cube.sides.get(EnumFacing.UP), quads);
        }
        ForgeHooksClient.setRenderLayer(null);
        assertSame(cube.sides.get(EnumFacing.UP), model.getQuads(null, EnumFacing.UP, 0));
    }

    @Test
    void withNoModelLoadedNothingChanges() {
        cells.hold(1, hold(CASING, EnumFacing.NORTH));
        MultimeshSlices.use(null);
        BlockPos pos = slice(EnumFacing.NORTH);
        assertSame(casing, block.getExtendedState(casing, OWN, pos));
        for (EnumFacing side : EnumFacing.VALUES) {
            assertTrue(block.doesSideBlockRendering(casing, OWN, pos, side));
        }
        for (BlockRenderLayer layer : BlockRenderLayer.values()) {
            assertEquals(layer == BlockRenderLayer.SOLID, block.canRenderInLayer(casing, layer));
            assertFalse(MultimeshSlices.addsLayer(layer));
        }
        assertFalse(MultimeshSlices.glows());
    }

    @Test
    void readersSeeWholeAnswersWhileHoldsChange() throws Exception {
        BlockPos pos = slice(EnumFacing.NORTH);
        cells.hold(1, hold(CASING, EnumFacing.NORTH));
        AtomicBoolean done = new AtomicBoolean();
        try (var readers = Executors.newFixedThreadPool(4)) {
            List<Future<Integer>> found = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                found.add(readers.submit(() -> {
                    int reads = 0;
                    do {
                        // id 1 holds it throughout, whatever the higher ids do
                        MultimeshCell cell = (MultimeshCell) at(pos);
                        assertNotNull(cell);
                        assertEquals(CASING, cell.model);
                        assertEquals(new BlockPos(1, 0, 0), cell.cell);
                        at(slice(EnumFacing.SOUTH));
                        reads++;
                    } while (!done.get());
                    return reads;
                }));
            }
            for (int i = 0; i < 2000; i++) {
                cells.hold(2 + i % 3, hold(CASING, EnumFacing.HORIZONTALS[i % 4]));
                if (i % 5 == 0) cells.release(2 + i % 3);
            }
            done.set(true);
            for (Future<Integer> reads : found) assertTrue(reads.get() > 0);
        }
    }

    /** A slice with a face for a fitted place, one for the empty place and one for a machine at rest. */
    private static MultimeshCatalog places() {
        String face = "{\"steel\":[[[0,0,0,0,1024],[0,1024,0,0,0],[1024,1024,0,1024,0],[1024,0,0,1024,1024]]]}";
        String body = "";
        for (String when :
                new String[] {"{\"fitted\":{\"place\":\"core\"}}", "{\"empty\":\"core\"}", "{\"state\":[\"idle\"]}"}) {
            body += (body.isEmpty() ? "" : ",") + "{\"cell\":[1,0,0],\"when\":" + when + ",\"faces\":" + face + "}";
        }
        return bake(("{\"format\":\"orthrus:multimesh/1\",\"front\":\"north\","
                        + "\"names\":{\"values\":[],\"places\":[\"core\"],\"classes\":[],"
                        + "\"tanks\":[],\"points\":[]},\"materials\":{\"steel\":"
                        + "{\"sprite\":\"example:blocks/steel\",\"role\":\"plain\"}},\"pieces\":{\"all\":"
                        + "{\"cells\":{\"own\":[[0,0,0]],\"slice\":[[1,0,0]]},\"moving\":[],\"points\":[],"
                        + "\"body\":[" + body + "]}},\"sizes\":[{\"count\":[1,1],\"pieces\":[\"all\"]}]}")
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    @Test
    void whatAMachineShowsAtRestIsAskedInItsLayers() {
        String face = "[[[0,0,0,0,1024],[0,1024,0,0,0],[1024,1024,0,1024,0],[1024,0,0,1024,1024]]]";
        String body = "";
        for (String material : new String[] {"hot", "pane"}) {
            body += (body.isEmpty() ? "" : ",") + "{\"cell\":[1,0,0],\"when\":{\"state\":[\"idle\"]},\"faces\":{\""
                    + material + "\":" + face + "}}";
        }
        catalogs.put(
                CASING,
                bake(("{\"format\":\"orthrus:multimesh/1\",\"front\":\"north\","
                    + "\"names\":{\"values\":[],\"places\":[],\"classes\":[],\"tanks\":[],\"points\":[]},"
                    + "\"materials\":{\"hot\":{\"sprite\":\"example:blocks/hot\",\"role\":\"glow\"},"
                    + "\"pane\":{\"sprite\":\"example:blocks/pane\",\"role\":\"plain\",\"layer\":\"translucent\"}},"
                    + "\"pieces\":{\"all\":{\"cells\":{\"own\":[[0,0,0]],\"slice\":[[1,0,0]]},\"moving\":[],"
                    + "\"points\":[],\"body\":[" + body + "]}},"
                                + "\"sizes\":[{\"count\":[1,1],\"pieces\":[\"all\"]}]}")
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        cells.expand();
        assertTrue(MultimeshSlices.glows());
        assertTrue(MultimeshSlices.addsLayer(BlockRenderLayer.TRANSLUCENT));
    }

    private static int partsAt(Map<BlockPos, MultimeshCell> cells) {
        return cells.get(slice(EnumFacing.NORTH)).parts.size();
    }

    @Test
    void anExchangeMeshesEachTouchedSectionOnce() {
        catalogs.put(CASING, places());
        cells.expand();
        MultimeshHold steel = new MultimeshHold(
                CONTROLLER, EnumFacing.NORTH, EnumFacing.NORTH, false, CASING, 1, Map.of("core", "steel"));
        cells.hold(1, hold(CASING, EnumFacing.NORTH));
        assertEquals(1, ((MultimeshCell) at(slice(EnumFacing.NORTH))).parts.size(), "the face of the empty place");
        game.rebuilt.clear();

        cells.hold(1, steel);
        assertEquals(1, ((MultimeshCell) at(slice(EnumFacing.NORTH))).parts.size(), "the face of the fitted place");
        assertEquals(List.of(new BlockPos(0, 0, 0)), game.rebuilt);
    }

    @Test
    void onlyAPreviewMeshesWhatAMachineAtRestShows() {
        MultimeshCatalog catalog = places();
        MultimeshHold hold = hold(CASING, EnumFacing.NORTH);
        assertEquals(1, partsAt(MultimeshExpansion.of(hold, catalog)));
        assertEquals(2, partsAt(MultimeshExpansion.of(hold, catalog, true)));
    }

    private static IBlockAccess view() {
        return (IBlockAccess) java.lang.reflect.Proxy.newProxyInstance(
                MultimeshCellsTest.class.getClassLoader(),
                new Class<?>[] {IBlockAccess.class},
                (proxy, method, args) -> {
                    throw new AssertionError(method.getName());
                });
    }

    /** A game of one world that notes what is meshed again. */
    private static final class Game implements MultimeshGame {

        final List<BlockPos> rebuilt = new ArrayList<>();
        IBlockState present = casing;
        boolean hatch;
        boolean arriving;
        IBlockAccess own = OWN;

        @Override
        public boolean owns(IBlockAccess world) {
            return world == own;
        }

        @Override
        public String refusal(MultimeshCell cell, IBlockState state) {
            return state.getBlock() instanceof IMultimeshBlock ? null : "no such block";
        }

        @Override
        public MultimeshCasings casings(IBlockState state) {
            return null;
        }

        @Override
        public IBlockState loaded(BlockPos pos) {
            return present;
        }

        @Override
        public boolean part(BlockPos pos) {
            return hatch;
        }

        @Override
        public boolean arriving(BlockPos pos) {
            return arriving;
        }

        @Override
        public void rebuild(int x, int y, int z) {
            rebuilt.add(new BlockPos(x, y, z));
        }
    }
}
