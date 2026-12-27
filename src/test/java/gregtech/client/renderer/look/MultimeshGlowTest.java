package gregtech.client.renderer.look;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.orthlib.api.render.DeclaredLayer;
import dev.orthlib.client.render.ProviderHandle;
import dev.orthlib.client.render.ProviderScope;
import dev.orthlib.client.render.TestRenderHost;
import gregtech.Bootstrap;
import gregtech.api.block.IMultimeshBlock;
import gregtech.api.block.MultimeshSliceSource;
import gregtech.api.block.MultimeshSlices;
import gregtech.api.block.VariantActiveBlock;
import gregtech.client.model.ActiveVariantBlockBakedModel;
import gregtech.client.renderer.EmissiveLayer;
import gregtech.common.blocks.MetaBlocks;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.block.model.ModelResourceLocation;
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

/** What a glowing casing draws while a glowing model is loaded, whichever pass asks about it first. */
class MultimeshGlowTest {

    private static final ResourceLocation MODEL = new ResourceLocation("example", "casing");
    private static final BlockPos CONTROLLER = new BlockPos(5, 5, 5);
    private static final BlockPos SLICE = CONTROLLER.add(
            MultimeshTurn.of(EnumFacing.NORTH, EnumFacing.NORTH, false).vector(new BlockPos(1, 0, 0)));

    private static final IBlockAccess WORLD = (IBlockAccess) Proxy.newProxyInstance(
            MultimeshGlowTest.class.getClassLoader(), new Class<?>[] {IBlockAccess.class}, (proxy, method, args) -> {
                throw new AssertionError(method.getName());
            });

    /** The first of the sample's five faces that are not a side of the block. */
    private static final int RELIEF = 6;

    private static final int RELIEFS = 5;

    private static List<VariantActiveBlock<?>> blocks;

    private TestRenderHost host;
    private ProviderHandle provider;
    private DeclaredLayer<?> layer;
    private MultimeshCells cells;

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
        TestMeshes.turnOn();
        // the one draws its plain texture in SOLID, the other in CUTOUT
        blocks = List.of(MetaBlocks.WIRE_COIL, MetaBlocks.FUSION_CASING);
    }

    @BeforeEach
    void load() {
        host = new TestRenderHost();
        EmissiveLayer.init();
        provider = host.registerProvider();
        layer = host.snapshot().layers().getFirst();

        JsonObject file = MultimeshSamples.json("accepted/casing.json");
        JsonObject glow = new JsonObject();
        glow.addProperty("sprite", "example:lamp");
        glow.addProperty("role", "glow");
        file.getAsJsonObject("materials").add("glow", glow);
        JsonObject faces = file.getAsJsonObject("pieces")
                .getAsJsonObject("all")
                .getAsJsonArray("body")
                .get(0)
                .getAsJsonObject()
                .getAsJsonObject("faces");
        JsonArray lamp = new JsonArray();
        lamp.add(faces.getAsJsonArray("casing").get(RELIEF));
        faces.add("glow", lamp);
        MultimeshCatalog catalog = MultimeshCatalog.bake(
                MultimeshReader.parse(file.toString().getBytes(StandardCharsets.UTF_8)),
                EmissivePolicy.DECLARED,
                MultimeshTestSprite::new,
                new MultimeshTestSprite("stand_in"),
                new Object(),
                Map.of(LookSink.BLOOM, layer),
                () -> {});
        cells = new MultimeshCells(new Game(), () -> Map.of(MODEL, catalog));
        cells.expand();
        cells.hold(1, new MultimeshHold(CONTROLLER, EnumFacing.NORTH, EnumFacing.NORTH, false, MODEL, 1, Map.of()));
        MultimeshSlices.use(cells);
        assertTrue(MultimeshSlices.addsLayer(BlockRenderLayer.CUTOUT));
    }

    @AfterEach
    void unload() {
        MultimeshSlices.use(null);
        ForgeHooksClient.setRenderLayer(null);
        try {
            EmissiveLayer.retire();
        } finally {
            host.close();
        }
    }

    @Test
    void theFirstPassToAskDoesNotDecide() {
        for (VariantActiveBlock<?> block : blocks) {
            IBlockState cube = state(block);
            IBlockState slice = MultimeshSlices.with(cube, WORLD, SLICE);
            assertNotNull(((IExtendedBlockState) slice).getValue(IMultimeshBlock.SLICE));

            MultimeshCellModel inFirst = new MultimeshCellModel(new Glowing());
            Drawn insideThen = inside(inFirst, cube, slice);
            Drawn outsideAfter = outside(inFirst, cube, slice);
            MultimeshCellModel outFirst = new MultimeshCellModel(new Glowing());
            Drawn outsideThen = outside(outFirst, cube, slice);
            Drawn insideAfter = inside(outFirst, cube, slice);
            assertEquals(insideThen, insideAfter, block + " in a scope");
            assertEquals(outsideThen, outsideAfter, block + " outside");

            // the glow is there, and once
            assertEquals(6, insideThen.cube.get("EMISSIVE casing_bloom"));
            assertEquals(6, outsideAfter.cube.get("CUTOUT casing_bloom"));
            assertEquals(6, count(insideThen.cube, "casing_bloom"));
            assertEquals(6, count(outsideAfter.cube, "casing_bloom"));
            assertEquals(6, count(insideThen.cube, "casing"));
            for (Drawn drawn : List.of(insideThen, outsideAfter)) {
                assertEquals(RELIEFS, count(drawn.slice, "casing_bloom"), block + " " + drawn);
                assertEquals(RELIEFS, count(drawn.slice, "casing"), block + " " + drawn);
            }

            // and the cube is what it is with no model loaded
            MultimeshSliceSource loaded = cells;
            MultimeshSlices.use(null);
            assertEquals(inside(new Glowing(), cube, cube).cube, insideThen.cube);
            assertEquals(outside(new Glowing(), cube, cube).cube, outsideAfter.cube);
            MultimeshSlices.use(loaded);
        }
    }

    @Test
    void theLayersKeptAreTheSameWhoeverAsksFirst() {
        for (VariantActiveBlock<?> block : blocks) {
            IBlockState state = state(block);
            Glowing model = new Glowing();
            MultimeshCasings outside = new MultimeshCasings(model, EmissiveLayer::isMember, 0);
            String fromOutside = layers(outside, state);
            for (boolean emissive : new boolean[] {false, true}) {
                MultimeshCasings inside = new MultimeshCasings(model, EmissiveLayer::isMember, 0);
                try (ProviderScope ignored = emissive ? provider.meshing(layer) : provider.providing()) {
                    assertEquals(fromOutside, layers(inside, state));
                }
                assertEquals(fromOutside, layers(inside, state));
                assertEquals(outside.casing(state), inside.casing(state));
            }
        }
    }

    /** With no emissive layer declared the glow is a look of the layer it falls back to, and is listed once. */
    @Test
    void withoutTheLayerAGlowingSideIsListedOnce() {
        EmissiveLayer.retire();
        assertNull(EmissiveLayer.declaredLayer());
        for (VariantActiveBlock<?> block : blocks) {
            MultimeshCatalog.Casing casing =
                    new MultimeshCasings(new Glowing(), EmissiveLayer::isMember, 0).casing(state(block));
            for (EnumFacing side : EnumFacing.VALUES) {
                List<MultimeshCatalog.Shown> shown = casing.shown(side);
                assertEquals(
                        List.of("casing", "casing_bloom"),
                        shown.stream()
                                .map(one -> one.look().sprite().getIconName())
                                .toList());
                assertEquals(
                        MultimeshPass.CUTOUT.layer(), shown.getLast().look().layer());
            }
        }
    }

    private static IBlockState state(VariantActiveBlock<?> block) {
        return ((IExtendedBlockState) block.getDefaultState()).withProperty(VariantActiveBlock.ACTIVE, true);
    }

    private static String layers(MultimeshCasings casings, IBlockState state) {
        int own = casings.layers(state);
        StringBuilder layers = new StringBuilder(MultimeshCasings.glows(own) ? "EMISSIVE" : "");
        for (BlockRenderLayer layer : BlockRenderLayer.values()) {
            if (MultimeshCasings.draws(own, layer)) layers.append(' ').append(layer.name());
        }
        return layers.toString();
    }

    /** As a renderer that meshes the emissive layer draws a block. */
    private Drawn inside(IBakedModel model, IBlockState cube, IBlockState slice) {
        Drawn drawn = new Drawn(new TreeMap<>(), new TreeMap<>());
        ForgeHooksClient.setRenderLayer(null);
        try (ProviderScope ignored = provider.meshing(layer)) {
            drawn.add("EMISSIVE", model, cube, slice);
        }
        try (ProviderScope ignored = provider.providing()) {
            drawn.addGameLayers(model, cube, slice);
        }
        return drawn;
    }

    /** As the game and previews draw a block. */
    private static Drawn outside(IBakedModel model, IBlockState cube, IBlockState slice) {
        Drawn drawn = new Drawn(new TreeMap<>(), new TreeMap<>());
        drawn.addGameLayers(model, cube, slice);
        return drawn;
    }

    private static int count(Map<String, Integer> drawn, String sprite) {
        return drawn.entrySet().stream()
                .filter(entry -> entry.getKey().endsWith(" " + sprite))
                .mapToInt(Map.Entry::getValue)
                .sum();
    }

    /** How many quads of each sprite are drawn in each layer, for a whole cube and for a slice's own faces. */
    private record Drawn(Map<String, Integer> cube, Map<String, Integer> slice) {

        void addGameLayers(IBakedModel model, IBlockState whole, IBlockState cell) {
            for (BlockRenderLayer layer : BlockRenderLayer.values()) {
                if (!whole.getBlock().canRenderInLayer(whole, layer)) continue;
                ForgeHooksClient.setRenderLayer(layer);
                add(layer.name(), model, whole, cell);
            }
            ForgeHooksClient.setRenderLayer(null);
        }

        void add(String layer, IBakedModel model, IBlockState whole, IBlockState cell) {
            for (EnumFacing side : EnumFacing.VALUES) count(cube, layer, model.getQuads(whole, side, 0));
            count(slice, layer, model.getQuads(cell, null, 0));
        }

        private static void count(Map<String, Integer> into, String layer, List<BakedQuad> quads) {
            for (BakedQuad quad : quads)
                into.merge(layer + " " + quad.getSprite().getIconName(), 1, Integer::sum);
        }
    }

    /** The model of a running casing: a plain texture and a glowing one over it, in a model that knows no layers. */
    private static final class Glowing extends ActiveVariantBlockBakedModel {

        private static final ModelResourceLocation NAME =
                new ModelResourceLocation(new ResourceLocation("example", "glowing"), "active=true");

        private final MultimeshTestCube cube;

        Glowing() {
            super(NAME, NAME, () -> true);
            Map<EnumFacing, List<BakedQuad>> sides = new EnumMap<>(EnumFacing.class);
            for (EnumFacing side : EnumFacing.VALUES) {
                List<BakedQuad> quads = new ArrayList<>();
                for (String sprite : List.of("casing", "casing_bloom")) {
                    quads.add(MultimeshTestCube.quad(
                            new MultimeshTestSprite(sprite), side, 0, 16, new float[] {0, 0, 16, 16}, 0, -1));
                }
                sides.put(side, quads);
            }
            cube = new MultimeshTestCube(sides);
        }

        @Override
        protected IBakedModel getModel(IBlockState state) {
            return cube;
        }
    }

    private static final class Game implements MultimeshGame {

        @Override
        public boolean owns(IBlockAccess world) {
            return world == WORLD;
        }

        @Override
        public String refusal(MultimeshCell cell, IBlockState state) {
            return null;
        }

        @Override
        public MultimeshCasings casings(IBlockState state) {
            return null;
        }

        @Override
        public IBlockState loaded(BlockPos pos) {
            return null;
        }

        @Override
        public boolean part(BlockPos pos) {
            return false;
        }

        @Override
        public boolean arriving(BlockPos pos) {
            return false;
        }

        @Override
        public void rebuild(int x, int y, int z) {}
    }
}
