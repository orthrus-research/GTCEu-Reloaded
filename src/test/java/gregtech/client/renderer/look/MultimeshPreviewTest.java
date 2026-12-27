package gregtech.client.renderer.look;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.Bootstrap;
import gregtech.api.block.IMultimeshBlock;
import gregtech.api.block.MultimeshSlices;
import gregtech.api.metatileentity.multiblock.MultiblockControllerBase;
import gregtech.api.metatileentity.multiblock.MultimeshUse;
import gregtech.client.utils.TrackedDummyWorld;
import gregtech.common.ConfigHolder;
import gregtech.common.blocks.MetaBlocks;
import gregtech.common.metatileentities.multi.electric.MetaTileEntityElectricBlastFurnace;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A preview's machine is drawn by that preview and by nothing else. */
class MultimeshPreviewTest {

    private static final ResourceLocation CASING = new ResourceLocation("example", "casing");
    private static final ResourceLocation LAMP = new ResourceLocation("example", "lamp");
    private static final BlockPos CONTROLLER = new BlockPos(5, 5, 5);
    private static final IBlockAccess CLIENT_WORLD = (IBlockAccess) java.lang.reflect.Proxy.newProxyInstance(
            MultimeshPreviewTest.class.getClassLoader(), new Class<?>[] {IBlockAccess.class}, (proxy, method, args) -> {
                throw new AssertionError(method.getName());
            });

    private static IBlockState casing;

    private final Map<ResourceLocation, MultimeshCatalog> catalogs = new HashMap<>();
    private final Game game = new Game();
    private final MultimeshCells cells = new MultimeshCells(game, () -> catalogs);

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
        TestMeshes.turnOn();
        casing = MetaBlocks.METAL_CASING.getDefaultState();
    }

    @BeforeEach
    void load() {
        catalogs.put(CASING, bake("accepted/casing.json"));
        catalogs.put(LAMP, bake("accepted/lamp.json"));
        cells.expand();
        MultimeshSlices.use(cells);
    }

    @AfterEach
    void unload() {
        MultimeshSlices.use(null);
    }

    private static MultimeshCatalog bake(String file) {
        return MultimeshCatalog.bake(
                MultimeshReader.parse(MultimeshSamples.bytes(file)),
                EmissivePolicy.PLAIN,
                MultimeshTestSprite::new,
                new MultimeshTestSprite("stand_in"),
                new Object(),
                Map.of(),
                () -> {});
    }

    private static MultimeshHold hold(ResourceLocation model) {
        return new MultimeshHold(CONTROLLER, EnumFacing.NORTH, EnumFacing.NORTH, false, model, 1, Map.of());
    }

    /** @return the positions of the whole structure of a model */
    private Set<BlockPos> structure(ResourceLocation model) {
        return MultimeshExpansion.of(hold(model), catalogs.get(model)).keySet();
    }

    private BlockPos slice() {
        return CONTROLLER.add(
                MultimeshTurn.of(EnumFacing.NORTH, EnumFacing.NORTH, false).vector(new BlockPos(1, 0, 0)));
    }

    private TrackedDummyWorld preview(ResourceLocation model) {
        TrackedDummyWorld world = new TrackedDummyWorld();
        world.setMultimeshPreview(cells.previewOf(hold(model), structure(model)));
        return world;
    }

    private Object model(IBlockAccess world) {
        MultimeshCell cell = (MultimeshCell) cells.at(world, slice(), casing);
        return cell == null ? null : cell.model;
    }

    @Test
    void aPreviewAndTheClientsWorldNeverShareAMachine() {
        TrackedDummyWorld world = preview(CASING);
        assertEquals(CASING, model(world));
        assertNull(model(CLIENT_WORLD), "a preview's machine");
        assertNull(model(new TrackedDummyWorld()), "another preview's machine");

        cells.hold(1, hold(LAMP));
        assertEquals(LAMP, model(CLIENT_WORLD));
        assertEquals(CASING, model(world));
        assertNull(model(new TrackedDummyWorld()), "the client world's machine");
        cells.release(1);
        assertEquals(CASING, model(world));
    }

    @Test
    void aServerWithoutModelsShowsBlocksWhateverThePlayerChose() {
        assertTrue(ConfigHolder.client.enableThreeDimensionalMachines);
        MultimeshPreview page = cells.previewOf(hold(CASING), structure(CASING));
        TrackedDummyWorld world = new TrackedDummyWorld();
        world.setMultimeshPreview(page);
        assertTrue(page.shows());
        try {
            MultimeshUse.setOnClient(false);
            assertFalse(page.shows());
            assertNull(model(world));
        } finally {
            MultimeshUse.setOnClient(true);
        }
        assertTrue(page.shows(), "the page was read before and is kept for the next server");
        assertEquals(CASING, model(world));
    }

    @Test
    void previewsKeepTheirOwnMachines() {
        TrackedDummyWorld first = preview(CASING);
        TrackedDummyWorld second = preview(LAMP);
        assertEquals(CASING, model(first));
        assertEquals(LAMP, model(second));
        assertEquals(List.of(), game.rebuilt, "a preview meshes nothing of the client's world");
    }

    @Test
    void theMachineGoesWithItsPreview() {
        TrackedDummyWorld world = preview(CASING);
        world.setMultimeshPreview(null);
        assertNull(model(world));
        assertNull(model(CLIENT_WORLD));
    }

    @Test
    void anotherStructureIsShownAsItsBlocksAndLoggedOnce() {
        Set<BlockPos> more = new java.util.HashSet<>(structure(CASING));
        more.add(CONTROLLER.up(40));
        for (int i = 0; i < 2; i++) {
            MultimeshPreview preview = cells.previewOf(hold(CASING), more);
            assertFalse(preview.shows());
            TrackedDummyWorld world = new TrackedDummyWorld();
            world.setMultimeshPreview(preview);
            assertNull(model(world));
        }
        assertEquals(1, cells.unshown());
    }

    @Test
    void aPreviewFollowsABake() {
        TrackedDummyWorld world = preview(CASING);
        MultimeshCatalog catalog = catalogs.remove(CASING);
        cells.expand();
        assertNull(model(world));
        catalogs.put(CASING, catalog);
        cells.expand();
        assertEquals(CASING, model(world));
    }

    @Test
    void onlyTheWholeViewShowsTheModel() {
        MultimeshPreview preview = cells.previewOf(hold(CASING), structure(CASING));
        AtomicInteger reads = new AtomicInteger();
        MultimeshPreviewView view = new MultimeshPreviewView((controller, blocks) -> {
            reads.incrementAndGet();
            return preview;
        });
        TrackedDummyWorld world = new TrackedDummyWorld();
        assertFalse(view.show(world, controller(), false), "a part is not read");
        assertEquals(0, reads.get());
        assertTrue(view.show(world, controller(), true));
        assertSame(preview, world.multimeshPreview());
        assertFalse(view.show(world, controller(), false));
        assertNull(world.multimeshPreview(), "a part shows its blocks");
        view.toggle();
        assertTrue(view.show(world, controller(), true), "the button stays");
        assertNull(world.multimeshPreview(), "the blocks were asked for");
        assertTrue(view.anew().blocks());
        view.reset();
        view.show(world, controller(), true);
        assertSame(preview, world.multimeshPreview());
        assertEquals(1, reads.get());
    }

    @Test
    void withoutAModelThereIsNothingToShow() {
        MultimeshPreviewView view = new MultimeshPreviewView((controller, blocks) -> null);
        TrackedDummyWorld world = new TrackedDummyWorld();
        assertFalse(view.show(world, controller(), true));
        assertNull(world.multimeshPreview());
        IBlockState plain = casing.getBlock().getExtendedState(casing, world, slice());
        assertNull(((net.minecraftforge.common.property.IExtendedBlockState) plain).getValue(IMultimeshBlock.SLICE));
    }

    /** Any controller: the view only hands it to the reader. */
    private static MultiblockControllerBase controller() {
        return new MetaTileEntityElectricBlastFurnace(new ResourceLocation("gregtech", "preview_view_test"));
    }

    /** A game of one world. */
    private static final class Game implements MultimeshGame {

        final List<BlockPos> rebuilt = new ArrayList<>();

        @Override
        public boolean owns(IBlockAccess world) {
            return world == CLIENT_WORLD;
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
            return casing;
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
