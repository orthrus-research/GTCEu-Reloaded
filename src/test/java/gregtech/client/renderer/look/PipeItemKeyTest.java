package gregtech.client.renderer.look;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import codechicken.lib.vec.uv.IconTransformation;
import gregtech.Bootstrap;
import gregtech.api.look.PipeLookKeys;
import gregtech.api.look.PipeLookState;
import gregtech.api.pipenet.block.BlockPipe;
import gregtech.api.pipenet.block.IPipeType;
import gregtech.api.pipenet.tile.IPipeTile;
import gregtech.api.unification.material.Material;
import gregtech.api.util.GTLog;
import gregtech.client.renderer.pipe.PipeRenderer;
import gregtech.common.pipelike.optical.BlockOpticalPipe;
import gregtech.common.pipelike.optical.OpticalPipeType;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ResourceLocation;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.core.Appender;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** What the model of a pipe's item is kept under, and what a description that fails leaves. */
class PipeItemKeyTest {

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
    }

    private final ItemLooks<Object, IBakedModel> items = new ItemLooks<>();
    private final PipeItemModel.Key probe = new PipeItemModel.Key();
    private int drawings;

    @Test
    void theTagReachesTheKeyThroughTheLook() {
        Tagged pipe = new Tagged();
        IBakedModel red = kept(pipe, stack(0xE04040));
        assertSame(red, kept(pipe, stack(0xE04040)), "an equal tag on another stack");
        assertNotSame(red, kept(pipe, stack(0x40E040)));
        assertEquals(2, drawings);
    }

    @Test
    void anotherLookKeyIsAnotherDrawing() {
        Tagged pipe = new Tagged();
        IBakedModel first = kept(pipe, stack(0xE04040));
        pipe.active = true;
        assertNotSame(first, kept(pipe, stack(0xE04040)));
        assertEquals(2, drawings);
    }

    @Test
    void anotherInsulationColourIsAnotherDrawing() {
        Tagged pipe = new Tagged();
        ItemStack first = stack(0xE04040);
        first.getTagCompound().setInteger("insulation", 0x202020);
        ItemStack second = stack(0xE04040);
        second.getTagCompound().setInteger("insulation", 0x808080);
        assertNotSame(kept(pipe, first), kept(pipe, second));
        assertEquals(2, drawings);
    }

    @Test
    void theItemIsConnectedNorthAndSouthAndNothingElse() {
        PipeLookState state = PipeItemModel.state(new Tagged(), stack(1));
        assertEquals(12, state.connections());
        assertEquals(0, state.blocked());
    }

    @Test
    void theQuadsRunFromNorthToSouth() {
        Tagged pipe = new Tagged();
        LookCatalog.Baked baked = ItemLooksTest.bake();
        try {
            float[] min = {1, 1, 1};
            float[] max = {0, 0, 0};
            for (BakedQuad quad : PipeItemModel.quads(baked, PipeItemModel.state(pipe, stack(1)))) {
                int stride = quad.getFormat().getIntegerSize();
                for (int v = 0; v < 4; v++) {
                    for (int axis = 0; axis < 3; axis++) {
                        float at = Float.intBitsToFloat(quad.getVertexData()[v * stride + axis]);
                        min[axis] = Math.min(min[axis], at);
                        max[axis] = Math.max(max[axis], at);
                    }
                }
            }
            assertEquals(0, min[2], 0.01F, "the north end");
            assertEquals(1, max[2], 0.01F, "the south end");
            for (int axis = 0; axis < 2; axis++) {
                assertTrue(min[axis] > 0.1F && max[axis] < 0.9F, "no arm to another side");
            }
        } finally {
            baked.catalog().close();
        }
    }

    @Test
    void aDescriptionThatThrowsDrawsTheStandInAndIsLoggedOnce() {
        Tagged pipe = new Tagged();
        pipe.broken = true;
        List<Object> logged = new ArrayList<>();
        IBakedModel missing = LookItemModel.drawn(List.of(), null);
        PipeItemModel model = new PipeItemModel(new ItemLooks.Failures((id, failure) -> logged.add(id)), () -> missing);
        LookCatalog.Baked baked = ItemLooksTest.bake();
        try {
            for (int draw = 0; draw < 10; draw++) {
                assertSame(missing, model.draw(baked, pipe, stack(1)));
            }
        } finally {
            baked.catalog().close();
        }
        assertEquals(List.of(pipe), logged);
    }

    @Test
    void anUndescribedItemIsDrawnByItsRendererOnEveryDraw() {
        DrawnBy pipe = new DrawnBy(new Body(false));
        IBakedModel missing = LookItemModel.drawn(List.of(), null);
        List<Object> logged = new ArrayList<>();
        PipeItemModel model = new PipeItemModel(new ItemLooks.Failures((id, failure) -> logged.add(id)), () -> missing);
        LookCatalog.Baked baked = ItemLooksTest.bake();
        try {
            for (int draw = 1; draw <= 3; draw++) {
                IBakedModel drawn = model.draw(baked, pipe, stack(1));
                assertNotSame(missing, drawn);
                // the middle, the two arms joined north and south and their open ends
                assertEquals(14, drawn.getQuads(null, null, 0).size());
                assertEquals(draw, ((Body) pipe.renderer).drawings);
            }
        } finally {
            baked.catalog().close();
        }
        assertEquals(List.of(), logged);
    }

    @Test
    void anItemWhoseRendererThrowsDrawsTheStandInAndIsLoggedOnce() {
        DrawnBy pipe = new DrawnBy(new Body(true));
        IBakedModel missing = LookItemModel.drawn(List.of(), null);
        List<Object> logged = new ArrayList<>();
        PipeItemModel model = new PipeItemModel(new ItemLooks.Failures((id, failure) -> logged.add(id)), () -> missing);
        LookCatalog.Baked baked = ItemLooksTest.bake();
        try {
            for (int draw = 0; draw < 10; draw++) {
                assertSame(missing, model.draw(baked, pipe, stack(1)));
            }
        } finally {
            baked.catalog().close();
        }
        assertEquals(List.of(pipe), logged);
    }

    @Test
    void anUndescribedItemWithNoRendererDrawsTheStandInAndIsLoggedOnce() {
        DrawnBy pipe = new DrawnBy(null);
        IBakedModel missing = LookItemModel.drawn(List.of(), null);
        List<Object> failed = new ArrayList<>();
        PipeItemModel model = new PipeItemModel(new ItemLooks.Failures((id, failure) -> failed.add(id)), () -> missing);
        LookCatalog.Baked baked = ItemLooksTest.bake();
        List<String> logged = new ArrayList<>();
        Logger logger = (Logger) GTLog.logger;
        Appender errors = new AbstractAppender("PipeItemKeyTestErrors", null, null, false) {

            @Override
            public void append(LogEvent event) {
                if (event.getLevel() == Level.ERROR)
                    logged.add(event.getMessage().getFormattedMessage());
            }
        };
        errors.start();
        logger.addAppender(errors);
        try {
            for (int draw = 0; draw < 10; draw++) {
                assertSame(missing, model.draw(baked, pipe, stack(1)));
            }
        } finally {
            logger.removeAppender(errors);
            errors.stop();
            baked.catalog().close();
        }
        // a pipe with no renderer is no failed drawing
        assertEquals(List.of(), failed);
        assertEquals(1, logged.size(), logged.toString());
        assertTrue(logged.get(0).contains("has no renderer"), logged.get(0));
    }

    private IBakedModel kept(Tagged pipe, ItemStack stack) {
        PipeLookState.Look look = new PipeLookState.Look();
        pipe.describeOwnItemLook(stack, look);
        // the probe is shared between draws, as the model's is
        return PipeItemModel.kept(items, probe, look, null, () -> {
            drawings++;
            return LookItemModel.drawn(List.of(), null);
        });
    }

    private static ItemStack stack(int colour) {
        ItemStack stack = new ItemStack(Items.IRON_INGOT);
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("colour", colour);
        stack.setTagCompound(tag);
        return stack;
    }

    /** An addon's pipe made of no material, with a renderer of its own and no description. */
    private static final class DrawnBy extends BlockOpticalPipe {

        final PipeRenderer renderer;

        DrawnBy(PipeRenderer renderer) {
            super(OpticalPipeType.NORMAL);
            this.renderer = renderer;
        }

        @Override
        public PipeRenderer getPipeRenderer() {
            return renderer;
        }

        @Override
        public OpticalPipeType getItemPipeType(ItemStack stack) {
            return OpticalPipeType.NORMAL;
        }
    }

    private static final class Body extends PipeRenderer {

        private final boolean broken;
        int drawings;

        Body(boolean broken) {
            super("test", new ResourceLocation("gtaddon", "test"));
            this.broken = broken;
        }

        @Override
        public void registerIcons(TextureMap map) {}

        @Override
        public void buildRenderer(
                PipeRenderContext context,
                BlockPipe<?, ?> pipe,
                IPipeTile<?, ?> tile,
                IPipeType<?> type,
                Material material) {
            if (broken) throw new IllegalStateException();
            drawings++;
            IconTransformation sprite = new IconTransformation(new ItemLooksTest.Sprite("body"));
            context.addOpenFaceRender(false, sprite).addSideRender(false, sprite);
        }

        @Override
        public TextureAtlasSprite getParticleTexture(IPipeType<?> type, Material material) {
            return new ItemLooksTest.Sprite("body");
        }
    }

    /** An addon's pipe whose item follows its stack's tag. */
    private static final class Tagged extends BlockOpticalPipe {

        boolean active;
        boolean broken;

        Tagged() {
            super(OpticalPipeType.NORMAL);
        }

        @Override
        public OpticalPipeType getItemPipeType(ItemStack stack) {
            return OpticalPipeType.NORMAL;
        }

        @Override
        protected void describeItemLook(
                ItemStack stack, OpticalPipeType type, Material material, PipeLookState.Look look) {
            if (broken) throw new IllegalStateException();
            look.key(PipeLookKeys.optical(active))
                    .colour(PipeLookState.COLOUR, stack.getTagCompound().getInteger("colour"))
                    .colour(PipeLookState.INSULATION, stack.getTagCompound().getInteger("insulation"));
        }
    }
}
