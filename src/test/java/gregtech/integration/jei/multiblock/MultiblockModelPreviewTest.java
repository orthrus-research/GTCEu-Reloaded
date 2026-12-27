package gregtech.integration.jei.multiblock;

import static gregtech.api.metatileentity.multiblock.MultiblockControllerBase.states;
import static org.junit.jupiter.api.Assertions.*;

import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.interfaces.IGregTechTileEntity;
import gregtech.api.metatileentity.multiblock.IMultiblockPart;
import gregtech.api.metatileentity.multiblock.MultiblockControllerBase;
import gregtech.api.pattern.BlockPattern;
import gregtech.api.pattern.FactoryBlockPattern;
import gregtech.api.pattern.PatternMatchContext;
import gregtech.api.util.GTLog;
import gregtech.client.renderer.ICubeRenderer;
import gregtech.client.renderer.look.MultimeshHold;
import gregtech.client.renderer.look.MultimeshPreview;
import gregtech.client.renderer.look.MultimeshTestPreviews;
import gregtech.client.utils.TrackedDummyWorld;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.init.Blocks;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** A controller that names a model, from the preview world to the page. */
class MultiblockModelPreviewTest {

    private static final ResourceLocation MODEL = new ResourceLocation("example", "page");

    private static PreviewTestRegistry registry;
    private static MultimeshTestPreviews models;
    private static ModelController named;
    private static ModelController failing;

    @BeforeAll
    static void setup() throws ReflectiveOperationException {
        registry = new PreviewTestRegistry();
        models = MultimeshTestPreviews.install(MODEL);
        named = registry.register(new ModelController(PreviewTestRegistry.id("named"), MODEL, false));
        failing = registry.register(new ModelController(
                PreviewTestRegistry.id("failing"), new ResourceLocation("example", "failing"), true));
    }

    @AfterAll
    static void restore() throws Exception {
        if (models != null) models.close();
        if (registry != null) registry.close();
    }

    @Test
    void theFormedMachinesLookReachesTheHold() {
        try (MultiblockPreviewEditor editor = editor(named)) {
            PreviewWorld scene = editor.activate();
            assertTrue(scene.valid, editor.message());
            TrackedDummyWorld world = (TrackedDummyWorld) scene.world;
            editor.snapshot().blocks.keySet().forEach(world.renderedBlocks::add);
            MultimeshPreview preview = MultimeshPreview.of(scene.controller, world.renderedBlocks);
            assertNotNull(preview);
            MultimeshHold hold = MultimeshTestPreviews.hold(preview);
            assertEquals(
                    new MultimeshHold(
                            scene.controller.getPos(),
                            EnumFacing.SOUTH,
                            EnumFacing.NORTH,
                            true,
                            MODEL,
                            1,
                            Map.of("lid", "steel")),
                    hold);
        }
    }

    @Test
    void thePageShowsTheModelAndGivesItUp() {
        EditableMultiblockInfoRecipeWrapper wrapper = new EditableMultiblockInfoRecipeWrapper(named);
        TrackedDummyWorld first = (TrackedDummyWorld) wrapper.getCurrentRenderer().world;
        assertNotNull(first.multimeshPreview(), "the model is shown, so the button is too");
        assertTrue(first.multimeshPreview().shows());
        wrapper.release();
        assertNull(first.multimeshPreview(), "release leaves no preview on the world");
        TrackedDummyWorld second = (TrackedDummyWorld) wrapper.getCurrentRenderer().world;
        assertNotNull(second.multimeshPreview(), "reopened");
        wrapper.release();
        assertNull(second.multimeshPreview());
    }

    @Test
    void aControllerThatThrowsWhileFormingIsShownAsItsBlocks() {
        List<LogEvent> logged = new ArrayList<>();
        Logger logger = (Logger) LogManager.getLogger(GTLog.logger.getName());
        AbstractAppender appender = new AbstractAppender("forming", null, null) {

            @Override
            public void append(LogEvent event) {
                if (event.getMessage().getFormattedMessage().startsWith("Forming ")) logged.add(event.toImmutable());
            }
        };
        appender.start();
        logger.addAppender(appender);
        try {
            EditableMultiblockInfoRecipeWrapper wrapper = new EditableMultiblockInfoRecipeWrapper(failing);
            for (int i = 0; i < 2; i++) {
                TrackedDummyWorld world = (TrackedDummyWorld) wrapper.getCurrentRenderer().world;
                assertNull(world.multimeshPreview());
                assertEquals(2, world.renderedBlocks.size(), "the page is whole");
                wrapper.release();
            }
            try (MultiblockPreviewEditor editor = editor(failing)) {
                PreviewWorld scene = editor.activate();
                assertNull(MultimeshPreview.of(scene.controller, ((TrackedDummyWorld) scene.world).renderedBlocks));
                assertFalse(scene.controller.isStructureFormed(), "nothing is left half formed");
            }
            assertEquals(1, logged.size());
        } finally {
            logger.removeAppender(appender);
        }
    }

    private static MultiblockPreviewEditor editor(MultiblockControllerBase controller) {
        return new MultiblockPreviewEditor(controller.getMatchingShapes(), TrackedDummyWorld::new);
    }

    private static final class ModelController extends MultiblockControllerBase {

        private final ResourceLocation model;
        private final boolean fails;

        private ModelController(ResourceLocation id, ResourceLocation model, boolean fails) {
            super(id);
            this.model = model;
            this.fails = fails;
        }

        @Override
        public MetaTileEntity createMetaTileEntity(IGregTechTileEntity holder) {
            return new ModelController(metaTileEntityId, model, fails);
        }

        @Override
        protected BlockPattern createStructurePattern() {
            return FactoryBlockPattern.start()
                    .aisle("SX")
                    .where('S', selfPredicate())
                    .where('X', states(Blocks.STONE.getDefaultState()))
                    .build();
        }

        @Override
        public boolean supportsPreviewEditing() {
            return true;
        }

        @Override
        public ResourceLocation getMultimesh() {
            return model;
        }

        @Override
        public int getMultimeshCount() {
            return 1;
        }

        @Override
        public Map<String, String> getMultimeshFitted() {
            return Map.of("lid", "steel", "gone", "");
        }

        @Override
        public boolean isFlipped() {
            return true;
        }

        @Override
        protected void formStructure(PatternMatchContext context) {
            super.formStructure(context);
            if (fails) throw new IllegalStateException("Needs a real world");
        }

        @Override
        protected void updateFormedValid() {}

        @Override
        public ICubeRenderer getBaseTexture(IMultiblockPart part) {
            return null;
        }
    }
}
