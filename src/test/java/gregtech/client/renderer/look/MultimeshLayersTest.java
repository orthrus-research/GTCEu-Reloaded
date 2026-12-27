package gregtech.client.renderer.look;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.orthlib.api.render.DeclaredLayer;
import dev.orthlib.client.render.ProviderHandle;
import dev.orthlib.client.render.ProviderScope;
import dev.orthlib.client.render.TestRenderHost;
import dev.orthlib.minecraft.appearance.LayerSet;
import dev.orthlib.minecraft.appearance.LayersByPosition;
import gregtech.Bootstrap;
import gregtech.api.block.IEmissiveLayerBlock;
import gregtech.api.block.MultimeshSlices;
import gregtech.api.block.VariantActiveBlock;
import gregtech.api.util.Mods;
import gregtech.client.model.ActiveVariantBlockBakedModel;
import gregtech.client.renderer.EmissiveLayer;
import gregtech.client.utils.TrackedDummyWorld;
import gregtech.common.ConfigHolder;
import gregtech.common.blocks.BlockGlassCasing;
import gregtech.common.blocks.MetaBlocks;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.block.Block;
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
import team.chisel.ctm.api.model.IModelCTM;
import team.chisel.ctm.api.util.RenderContextList;
import team.chisel.ctm.client.model.AbstractCTMBakedModel;

/** The layers a block leaves to a renderer at a position: never one it has quads in there. */
class MultimeshLayersTest {

    private static final ResourceLocation MODEL = new ResourceLocation("example", "model");
    private static final BlockPos CONTROLLER = new BlockPos(5, 5, 5);
    /** A second machine, sharing no block with the first one's smallest models. */
    private static final BlockPos OTHER_PLACE = new BlockPos(9, 5, 7);
    /** A second model. */
    private static final ResourceLocation KEPT = new ResourceLocation("example", "kept");
    /** No hold of these tests reaches it. */
    private static final BlockPos ALONE = new BlockPos(90, 5, 90);

    private static final IBlockAccess WORLD = (IBlockAccess) Proxy.newProxyInstance(
            MultimeshLayersTest.class.getClassLoader(), new Class<?>[] {IBlockAccess.class}, (proxy, method, args) -> {
                throw new AssertionError(method.getName());
            });

    private static final List<String> SAMPLES = List.of(
            "mixed",
            "casing",
            "lamp",
            "deck",
            "basin",
            "bridge",
            "chimney",
            "drum",
            "edges",
            "handover",
            "lopsided",
            "pistons",
            "tank",
            "vessel");

    private static List<IBlockState> states;

    private TestRenderHost host;
    private ProviderHandle provider;
    private DeclaredLayer<?> layer;
    private final Game game = new Game();
    private final Map<ResourceLocation, MultimeshCatalog> catalogs = new LinkedHashMap<>();
    private final MultimeshCells cells = new MultimeshCells(game, () -> catalogs);

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
        TestMeshes.turnOn();
        BlockGlassCasing glass = (BlockGlassCasing) MetaBlocks.TRANSPARENT_CASING;
        states = List.of(
                MetaBlocks.METAL_CASING.getDefaultState(),
                glass.getState(BlockGlassCasing.CasingType.TEMPERED_GLASS),
                MetaBlocks.WIRE_COIL.getDefaultState(),
                MetaBlocks.FUSION_CASING.getDefaultState());
    }

    @BeforeEach
    void load() {
        host = new TestRenderHost();
        EmissiveLayer.init();
        provider = host.registerProvider();
        layer = host.snapshot().layers().getFirst();
        for (IBlockState state : states) game.models.put(state, model(state));
        MultimeshSlices.use(cells);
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
    void everyLayerWithQuadsStays() {
        int slices = 0;
        for (EmissivePolicy policy : EmissivePolicy.values()) {
            for (String sample : SAMPLES) {
                catalogs.put(MODEL, bake(sample, policy));
                cells.expand();
                for (boolean flipped : new boolean[] {false, true}) {
                    for (EnumFacing front : EnumFacing.VALUES) {
                        cells.hold(1, hold(front, flipped));
                        for (BlockPos pos : places()) {
                            for (IBlockState state : states) {
                                slices += check(pos, state, sample + " " + policy + " " + front + " " + flipped);
                            }
                        }
                    }
                }
            }
        }
        assertTrue(slices > 0);
    }

    /** @return 1 if the block draws a slice there */
    private int check(BlockPos pos, IBlockState state, String what) {
        IBlockState extended = extended(state, pos);
        assertSame(state, ((IExtendedBlockState) extended).getClean(), "a clean state is a single instance");
        IBakedModel model = game.models.get(state);
        String at = what + " " + pos.subtract(CONTROLLER) + " " + state;

        // outside a scope there are the game's layers alone
        Set<String> outside = narrowed(pos, state, false);
        for (BlockRenderLayer one : BlockRenderLayer.values()) {
            ForgeHooksClient.setRenderLayer(one);
            if (state.getBlock().canRenderInLayer(state, one) && draws(model, extended)) {
                assertTrue(outside.contains(one.name()), at + " outside " + one);
            }
        }
        ForgeHooksClient.setRenderLayer(null);

        try (ProviderScope ignored = provider.providing()) {
            Set<String> inside = narrowed(pos, state, true);
            for (BlockRenderLayer one : BlockRenderLayer.values()) {
                ForgeHooksClient.setRenderLayer(one);
                if (state.getBlock().canRenderInLayer(state, one) && draws(model, extended)) {
                    assertTrue(inside.contains(one.name()), at + " inside " + one);
                }
            }
            ForgeHooksClient.setRenderLayer(null);
        }
        Set<String> declared = narrowed(pos, state, true);
        try (ProviderScope ignored = provider.meshing(layer)) {
            if ((MultimeshSlices.glows() || emits(state)) && draws(model, extended)) {
                assertTrue(declared.contains("EMISSIVE"), at + " declared");
            }
        }
        return cells.at(WORLD, pos, state) != null ? 1 : 0;
    }

    @Test
    void withNoHoldOnlyTheGlowsLayersAreKept() {
        catalogs.put(MODEL, bake("mixed", EmissivePolicy.DECLARED));
        cells.expand();
        for (IBlockState state : states) {
            Block block = state.getBlock();
            Set<String> own = new LinkedHashSet<>();
            MultimeshSlices.use(null);
            for (BlockRenderLayer one : BlockRenderLayer.values()) {
                if (EmissiveLayer.apart(() -> block.canRenderInLayer(state, one))) own.add(one.name());
            }
            if (emits(state)) own.add("EMISSIVE");
            MultimeshSlices.use(cells);
            assertTrue(MultimeshSlices.addsLayer(BlockRenderLayer.TRANSLUCENT));

            // what glows falls back to CUTOUT, which stays, as does every layer not added for the models
            Set<String> kept = new LinkedHashSet<>(own);
            kept.add(EmissiveLayer.FALLBACK.name());
            for (BlockRenderLayer one : BlockRenderLayer.values()) {
                if (!MultimeshSlices.addsLayer(one)) kept.add(one.name());
            }
            Set<String> outside = narrowed(ALONE, state, false);
            Set<String> listed = new LinkedHashSet<>(kept);
            listed.remove("EMISSIVE");
            assertEquals(listed, outside, state.toString());
            try (ProviderScope ignored = provider.providing()) {
                assertEquals(kept, narrowed(ALONE, state, true), state.toString());
            }
        }
        // and something was there to remove
        assertFalse(narrowed(ALONE, states.getFirst(), true).contains("TRANSLUCENT"));
    }

    @Test
    void withNoModelLoadedNothingIsAsked() {
        catalogs.put(MODEL, bake("mixed", EmissivePolicy.DECLARED));
        cells.expand();
        MultimeshSlices.use(null);
        for (IBlockState state : states) {
            assertEquals(all(), narrowed(ALONE, state, true));
        }
        assertEquals(0, game.lookups.get());
    }

    @Test
    void aForeignOrFailingModelRemovesNothing() {
        catalogs.put(MODEL, bake("mixed", EmissivePolicy.DECLARED));
        cells.expand();
        IBlockState state = states.getFirst();
        game.models.clear();
        assertEquals(all(), narrowed(ALONE, state, true));

        game.models.put(state, new MultimeshCellModel(new MultimeshTestCube(), asked -> {
            throw new IllegalStateException("on purpose");
        }));
        long allowed = 0xF | 1L << 32;
        assertEquals(
                allowed,
                LayersByPosition.narrowed(
                        WORLD,
                        ALONE,
                        state,
                        allowed,
                        new LayerSet(host.snapshot().layers())));
    }

    @Test
    void threadsAskingAtOnceAgree() throws Exception {
        catalogs.put(MODEL, bake("mixed", EmissivePolicy.DECLARED));
        cells.expand();
        cells.hold(1, hold(EnumFacing.NORTH, false));
        List<BlockPos> places = places();
        Map<String, Set<String>> alone = new LinkedHashMap<>();
        for (IBlockState state : states) {
            for (BlockPos pos : places) alone.put(state + " " + pos, narrowed(pos, state, true));
        }
        for (int round = 0; round < 20; round++) {
            // new models, so that the threads also race to read the cubes
            for (IBlockState state : states) game.models.put(state, model(state));
            try (var threads = Executors.newFixedThreadPool(4)) {
                List<Future<?>> done = new ArrayList<>();
                for (int i = 0; i < 4; i++) {
                    done.add(threads.submit(() -> {
                        for (IBlockState state : states) {
                            for (BlockPos pos : places) {
                                assertEquals(alone.get(state + " " + pos), narrowed(pos, state, true));
                            }
                        }
                    }));
                }
                for (Future<?> one : done) one.get();
            }
        }
    }

    @Test
    void aLayerTheConnectedTexturesDrawInStays() throws Exception {
        catalogs.put(MODEL, bake("mixed", EmissivePolicy.DECLARED));
        cells.expand();
        // an addon's casing that does not ask the models which layers it draws in
        BlockGlassCasing addon = new BlockGlassCasing() {

            @Override
            public boolean canRenderInLayer(IBlockState state, BlockRenderLayer layer) {
                return layer == BlockRenderLayer.SOLID;
            }
        };
        IBlockState state = addon.getState(BlockGlassCasing.CasingType.TEMPERED_GLASS);
        // connected faces are no quads of the model's sides
        IModelCTM connected = (IModelCTM) Proxy.newProxyInstance(
                IModelCTM.class.getClassLoader(),
                new Class<?>[] {IModelCTM.class},
                (proxy, method, args) ->
                        method.getName().equals("canRenderInLayer") && args[1] == BlockRenderLayer.TRANSLUCENT);
        AbstractCTMBakedModel cube = new AbstractCTMBakedModel(connected, new MultimeshTestCube()) {

            @Override
            protected AbstractCTMBakedModel createModel(
                    IBlockState asked, IModelCTM model, RenderContextList context, long rand) {
                throw new AssertionError();
            }
        };
        game.models.put(state, model(state));
        assertFalse(narrowed(ALONE, state, true).contains("TRANSLUCENT"), "without the mod's model");

        Field loaded = field(Mods.class, "modLoaded");
        Object before = loaded.get(Mods.CTM);
        loaded.set(Mods.CTM, true);
        try {
            game.models.put(state, new MultimeshCellModel(cube, MultimeshLayersTest::emits));
            Set<String> left = narrowed(ALONE, state, true);
            assertFalse(left.contains("CUTOUT_MIPPED"), "the layers were asked about: " + left);
            assertTrue(left.contains("TRANSLUCENT"), left.toString());
        } finally {
            loaded.set(Mods.CTM, before);
        }
    }

    @Test
    void theGlowsGameLayerStays() {
        boolean before = ConfigHolder.client.machinesEmissiveTextures;
        ConfigHolder.client.machinesEmissiveTextures = false;
        try {
            // nothing but the glow asks for CUTOUT_MIPPED, which is where it is drawn with this setting
            catalogs.put(MODEL, bake(withFaces("glow"), EmissivePolicy.DECLARED));
            cells.expand();
            assertTrue(MultimeshSlices.addsLayer(BlockRenderLayer.CUTOUT_MIPPED));
            assertTrue(narrowed(ALONE, states.getFirst(), true).contains("CUTOUT_MIPPED"));
        } finally {
            ConfigHolder.client.machinesEmissiveTextures = before;
        }
    }

    /**
     * What glows may fall back to CUTOUT. No face of a model's own maps to that layer today, so this one is added to
     * the layers of the bake by hand.
     */
    @Test
    void theEmissiveFallbackStays() throws Exception {
        boolean before = ConfigHolder.client.machinesEmissiveTextures;
        ConfigHolder.client.machinesEmissiveTextures = false;
        try {
            catalogs.put(MODEL, bake("mixed", EmissivePolicy.DECLARED));
            cells.expand();
            Field layers = field(MultimeshCells.class, "layers");
            layers.setInt(cells, layers.getInt(cells) | 1 << EmissiveLayer.FALLBACK.ordinal());
            assertTrue(MultimeshSlices.addsLayer(EmissiveLayer.FALLBACK));
            assertTrue(narrowed(ALONE, states.getFirst(), true).contains(EmissiveLayer.FALLBACK.name()));
        } finally {
            ConfigHolder.client.machinesEmissiveTextures = before;
        }
    }

    @Test
    void manyNewStatesAskedAtOnceAreAnsweredFromMapsThatNeverChange() throws Exception {
        List<IBlockState> many = new ArrayList<>();
        for (Block block : Block.REGISTRY) {
            many.addAll(block.getBlockState().getValidStates());
        }
        assertTrue(many.size() > 1000);
        MultimeshCasings alone = new MultimeshCasings(new MultimeshTestCube(), state -> false, 0);
        List<Integer> expected = many.stream().map(alone::layers).toList();

        Field field = field(MultimeshCasings.class, "layers");
        MultimeshCasings shared = new MultimeshCasings(new MultimeshTestCube(), state -> false, 0);
        shared.layers(many.getFirst());
        Map<?, ?> published = (Map<?, ?>) field.get(shared);
        shared.layers(many.get(1));
        assertEquals(1, published.size(), "a map is read without a lock, so it never changes once published");

        try (var threads = Executors.newFixedThreadPool(8)) {
            List<Future<?>> done = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                int start = i * many.size() / 8;
                done.add(threads.submit(() -> {
                    for (int j = 0; j < many.size(); j++) {
                        int at = (start + j) % many.size();
                        assertEquals(
                                expected.get(at),
                                shared.layers(many.get(at)),
                                many.get(at).toString());
                    }
                }));
            }
            for (Future<?> one : done) one.get();
        }
    }

    @Test
    void whereverTheLayersChangeTheSectionIsMeshedAgain() {
        // one model that stays loaded and is held by nothing keeps the layers added for the models the same
        catalogs.put(KEPT, bake("mixed", EmissivePolicy.DECLARED));
        catalogs.put(MODEL, bake("mixed", EmissivePolicy.DECLARED));
        cells.expand();
        List<Runnable> changes = List.of(
                () -> cells.hold(1, hold(EnumFacing.NORTH, false)),
                () -> cells.hold(2, hold(OTHER_PLACE, MODEL, EnumFacing.NORTH)),
                () -> cells.hold(1, hold(EnumFacing.EAST, false)),
                () -> rebake(bake("casing", EmissivePolicy.DECLARED)),
                () -> cells.release(1),
                () -> rebake(bake("mixed", EmissivePolicy.DECLARED)),
                () -> cells.release(2));
        int changed = 0;
        Map<BlockPos, List<Set<String>>> before = everywhere();
        for (int i = 0; i < changes.size(); i++) {
            game.rebuilt.clear();
            changes.get(i).run();
            Map<BlockPos, List<Set<String>>> now = everywhere();
            for (var entry : now.entrySet()) {
                if (entry.getValue().equals(before.get(entry.getKey()))) continue;
                changed++;
                BlockPos pos = entry.getKey();
                assertTrue(
                        game.rebuilt.contains(new BlockPos(pos.getX() >> 4, pos.getY() >> 4, pos.getZ() >> 4)),
                        "change " + i + " at " + pos);
            }
            before = now;
        }
        assertTrue(changed > 0);
    }

    @Test
    void threadsNarrowWhileHoldsAndBakesChange() throws Exception {
        catalogs.put(MODEL, bake("mixed", EmissivePolicy.DECLARED));
        cells.expand();
        cells.hold(1, hold(EnumFacing.NORTH, false));
        List<BlockPos> places = places();
        Map<IBlockState, Set<String>> own = new LinkedHashMap<>();
        MultimeshSlices.use(null);
        for (IBlockState state : states) {
            Set<String> claimed = new LinkedHashSet<>();
            for (BlockRenderLayer one : BlockRenderLayer.values()) {
                if (EmissiveLayer.apart(() -> state.getBlock().canRenderInLayer(state, one))) claimed.add(one.name());
            }
            own.put(state, claimed);
        }
        MultimeshSlices.use(cells);
        List<MultimeshCatalog> models =
                List.of(bake("mixed", EmissivePolicy.DECLARED), bake("casing", EmissivePolicy.DECLARED));

        AtomicBoolean changing = new AtomicBoolean(true);
        try (var threads = Executors.newFixedThreadPool(4)) {
            List<Future<?>> done = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                done.add(threads.submit(() -> {
                    do {
                        for (BlockPos pos : places) {
                            for (IBlockState state : states) {
                                Set<String> left = narrowed(pos, state, true);
                                assertTrue(left.containsAll(own.get(state)), pos + " " + state + " " + left);
                            }
                        }
                    } while (changing.get());
                }));
            }
            try {
                for (int round = 0; round < 300; round++) {
                    cells.release(1);
                    if (round % 10 == 0) rebake(models.get(round / 10 % 2));
                    cells.hold(1, hold(EnumFacing.HORIZONTALS[round % 4], false));
                }
            } finally {
                changing.set(false);
            }
            for (Future<?> one : done) one.get();
        }

        rebake(models.getFirst());
        cells.hold(1, hold(EnumFacing.NORTH, false));
        Map<BlockPos, List<Set<String>>> after = everywhere();
        cells.release(1);
        cells.expand();
        cells.hold(1, hold(EnumFacing.NORTH, false));
        assertEquals(everywhere(), after);
    }

    @Test
    void previewsAndTheClientsWorldAreNarrowedByTheirOwnMachines() {
        catalogs.put(MODEL, bake("mixed", EmissivePolicy.DECLARED));
        catalogs.put(KEPT, bake("casing", EmissivePolicy.DECLARED));
        cells.expand();
        ResourceLocation[] machines = {null, MODEL, KEPT};
        Map<ResourceLocation, Map<BlockPos, List<Set<String>>>> alone = new HashMap<>();
        for (ResourceLocation machine : machines) {
            if (machine != null) cells.hold(1, hold(CONTROLLER, machine, EnumFacing.NORTH));
            alone.put(machine, everywhere());
            cells.release(1);
        }
        assertNotEquals(alone.get(MODEL), alone.get(KEPT));
        assertNotEquals(alone.get(MODEL), alone.get(null));

        TrackedDummyWorld first = preview(MODEL);
        TrackedDummyWorld second = preview(KEPT);
        TrackedDummyWorld plain = new TrackedDummyWorld();
        for (ResourceLocation held : machines) {
            if (held == null) cells.release(1);
            else cells.hold(1, hold(CONTROLLER, held, EnumFacing.NORTH));
            assertEquals(alone.get(held), everywhere(WORLD), "client " + held);
            assertEquals(alone.get(MODEL), everywhere(first), "first " + held);
            assertEquals(alone.get(KEPT), everywhere(second), "second " + held);
            assertEquals(alone.get(null), everywhere(plain), "plain " + held);
        }
    }

    @Test
    void anAddonsSubclassKeepsWhatItClaimsForItsStoredState() {
        catalogs.put(MODEL, bake("mixed", EmissivePolicy.DECLARED));
        cells.expand();
        BlockGlassCasing addon = new BlockGlassCasing() {

            @Override
            public boolean canRenderInLayer(IBlockState state, BlockRenderLayer layer) {
                return layer == BlockRenderLayer.CUTOUT_MIPPED || super.canRenderInLayer(state, layer);
            }

            @Override
            public IBlockState getActualState(IBlockState state, IBlockAccess world, BlockPos pos) {
                return getState(CasingType.FUSION_GLASS);
            }
        };
        IBlockState state = addon.getState(BlockGlassCasing.CasingType.TEMPERED_GLASS);
        game.models.put(state, model(state));
        Set<String> left = narrowed(ALONE, state, true);
        assertTrue(left.contains("CUTOUT_MIPPED"), "claimed by the override: " + left);
        assertTrue(left.contains("TRANSLUCENT"), "claimed for the stored state: " + left);

        // the actual state's variant claims no translucent layer; stored as it, the block does not keep it
        IBlockState other = addon.getState(BlockGlassCasing.CasingType.FUSION_GLASS);
        game.models.put(other, model(other));
        left = narrowed(ALONE, other, true);
        assertFalse(left.contains("TRANSLUCENT"), left.toString());
        assertTrue(left.contains("CUTOUT_MIPPED"), "claimed by the override: " + left);
    }

    private TrackedDummyWorld preview(ResourceLocation model) {
        MultimeshHold hold = hold(CONTROLLER, model, EnumFacing.NORTH);
        MultimeshPreview preview = cells.previewOf(
                hold, MultimeshExpansion.of(hold, catalogs.get(model)).keySet());
        assertTrue(preview.shows());
        TrackedDummyWorld world = new TrackedDummyWorld();
        world.setMultimeshPreview(preview);
        return world;
    }

    private void rebake(MultimeshCatalog catalog) {
        catalogs.put(MODEL, catalog);
        cells.expand();
    }

    private Map<BlockPos, List<Set<String>>> everywhere() {
        return everywhere(WORLD);
    }

    /** @return what is left of every state's layers, at each position around the controllers */
    private Map<BlockPos, List<Set<String>>> everywhere(IBlockAccess world) {
        Map<BlockPos, List<Set<String>>> everywhere = new HashMap<>();
        for (BlockPos pos : BlockPos.getAllInBox(CONTROLLER.add(-9, -9, -9), OTHER_PLACE.add(9, 9, 9))) {
            everywhere.put(
                    pos,
                    states.stream()
                            .map(state -> narrowed(world, pos, state, true))
                            .toList());
        }
        return everywhere;
    }

    /** @return the positions the hold claims and one it does not */
    private List<BlockPos> places() {
        List<BlockPos> places = new ArrayList<>();
        places.add(ALONE);
        IBlockState any = states.getFirst();
        for (BlockPos pos : BlockPos.getAllInBox(CONTROLLER.add(-9, -9, -9), CONTROLLER.add(9, 9, 9))) {
            if (cells.at(WORLD, pos, any) != null) places.add(pos);
        }
        return places;
    }

    /** As the block's extended state, without asking the running game whether it is active. */
    private static IBlockState extended(IBlockState state, BlockPos pos) {
        IBlockState listed = state.getBlock() instanceof VariantActiveBlock<?>
                ? ((IExtendedBlockState) state).withProperty(VariantActiveBlock.ACTIVE, true)
                : state;
        return MultimeshSlices.with(listed, WORLD, pos);
    }

    private Set<String> narrowed(BlockPos pos, IBlockState state, boolean scratchDeclared) {
        return narrowed(WORLD, pos, state, scratchDeclared);
    }

    private Set<String> narrowed(IBlockAccess world, BlockPos pos, IBlockState state, boolean scratchDeclared) {
        LayerSet scratch = new LayerSet(host.snapshot().layers());
        long allowed = 0xF | (scratchDeclared ? 1L << 32 : 0);
        LayersByPosition.narrowed(world, pos, state, allowed, scratch);
        return names(scratch);
    }

    private Set<String> names(LayerSet set) {
        Set<String> names = new LinkedHashSet<>();
        for (BlockRenderLayer one : BlockRenderLayer.values()) {
            if (set.has(one)) names.add(one.name());
        }
        if (set.has(layer)) names.add("EMISSIVE");
        return names;
    }

    private static Set<String> all() {
        return Set.of("SOLID", "CUTOUT_MIPPED", "CUTOUT", "TRANSLUCENT", "EMISSIVE");
    }

    private static boolean draws(IBakedModel model, IBlockState state) {
        if (!model.getQuads(state, null, 0).isEmpty()) return true;
        for (EnumFacing side : EnumFacing.VALUES) {
            if (!model.getQuads(state, side, 0).isEmpty()) return true;
        }
        return false;
    }

    private static MultimeshCellModel model(IBlockState state) {
        return new MultimeshCellModel(
                state.getBlock() instanceof VariantActiveBlock<?> ? new Glowing() : new MultimeshTestCube(),
                MultimeshLayersTest::emits);
    }

    /** As the layer's membership, without the textures of a model, which only the running game has. */
    private static boolean emits(IBlockState state) {
        return state.getBlock() instanceof IEmissiveLayerBlock block && block.isInEmissiveLayer(state);
    }

    private static MultimeshHold hold(EnumFacing front, boolean flipped) {
        return new MultimeshHold(CONTROLLER, front, EnumFacing.NORTH, flipped, MODEL, 1, Map.of());
    }

    private static MultimeshHold hold(BlockPos controller, ResourceLocation model, EnumFacing front) {
        return new MultimeshHold(controller, front, EnumFacing.NORTH, false, model, 1, Map.of());
    }

    private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private MultimeshCatalog bake(String sample, EmissivePolicy policy) {
        return sample.equals("mixed")
                ? bake(mixed(), policy)
                : bake(MultimeshSamples.bytes("accepted/" + sample + ".json"), policy);
    }

    private MultimeshCatalog bake(JsonObject file, EmissivePolicy policy) {
        return bake(file.toString().getBytes(StandardCharsets.UTF_8), policy);
    }

    private MultimeshCatalog bake(byte[] bytes, EmissivePolicy policy) {
        return MultimeshCatalog.bake(
                MultimeshReader.parse(bytes),
                policy,
                MultimeshTestSprite::new,
                new MultimeshTestSprite("stand_in"),
                new Object(),
                Map.of(LookSink.BLOOM, layer),
                () -> {});
    }

    /** The casing sample with a face of its own in every kind of layer. */
    private static JsonObject mixed() {
        return withFaces("glow", "cutout", "translucent");
    }

    /** @return the casing sample with faces of its own: glowing ones, or plain ones in the named layer */
    private static JsonObject withFaces(String... names) {
        JsonObject file = MultimeshSamples.json("accepted/casing.json");
        JsonObject faces = file.getAsJsonObject("pieces")
                .getAsJsonObject("all")
                .getAsJsonArray("body")
                .get(0)
                .getAsJsonObject()
                .getAsJsonObject("faces");
        int face = 6;
        for (String name : names) {
            JsonObject material = new JsonObject();
            material.addProperty("sprite", "example:" + name);
            material.addProperty("role", name.equals("glow") ? name : "plain");
            if (!name.equals("glow")) material.addProperty("layer", name);
            file.getAsJsonObject("materials").add(name, material);
            JsonArray own = new JsonArray();
            own.add(faces.getAsJsonArray("casing").get(face++));
            faces.add(name, own);
        }
        return file;
    }

    /** The model of a running casing: a plain texture and a glowing one over it. */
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

        final Map<IBlockState, MultimeshCellModel> models = new ConcurrentHashMap<>();
        final AtomicInteger lookups = new AtomicInteger();
        final Set<BlockPos> rebuilt = new HashSet<>();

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
            lookups.incrementAndGet();
            MultimeshCellModel model = models.get(state);
            return model == null ? null : model.casings();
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
        public void rebuild(int x, int y, int z) {
            rebuilt.add(new BlockPos(x, y, z));
        }
    }
}
