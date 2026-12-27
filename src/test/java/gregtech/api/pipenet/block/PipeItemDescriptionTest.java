package gregtech.api.pipenet.block;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gregtech.api.look.PipeLookState;
import gregtech.api.unification.material.Material;
import gregtech.api.unification.material.registry.MaterialRegistry;
import gregtech.client.renderer.pipe.PipeRenderer;
import gregtech.common.pipelike.cable.BlockCable;
import gregtech.common.pipelike.fluidpipe.BlockFluidPipe;
import gregtech.common.pipelike.fluidpipe.FluidPipeType;
import gregtech.common.pipelike.itempipe.BlockItemPipe;
import gregtech.common.pipelike.laser.BlockLaserPipe;
import gregtech.common.pipelike.optical.BlockOpticalPipe;
import gregtech.common.pipelike.optical.OpticalPipeType;
import net.minecraft.item.ItemStack;
import org.junit.jupiter.api.Test;

/** Which pipe blocks describe their items and their placed looks. */
class PipeItemDescriptionTest {

    private static boolean describes(Class<?> pipe) {
        return BlockPipe.LookDescription.ITEM.get(pipe);
    }

    @Test
    void thisModsPipesDescribeTheirItems() {
        for (Class<?> pipe : new Class<?>[] {
            BlockCable.class, BlockFluidPipe.class, BlockItemPipe.class, BlockLaserPipe.class, BlockOpticalPipe.class
        }) {
            assertTrue(describes(pipe), pipe.getSimpleName());
        }
    }

    @Test
    void thisModsMaterialPipesDescribeTheirPlacedLooks() {
        // one that did not would be drawn by its renderer each time it is meshed
        for (Class<?> pipe : new Class<?>[] {BlockCable.class, BlockFluidPipe.class, BlockItemPipe.class}) {
            assertTrue(BlockPipe.LookDescription.PLACED.get(pipe), pipe.getSimpleName());
        }
    }

    @Test
    void aPipeWithItsOwnRendererAndNoDescriptionHasNoPlacedLook() {
        assertTrue(BlockPipe.LookDescription.PLACED.get(BlockLaserPipe.class));
        assertTrue(BlockPipe.LookDescription.PLACED.get(BlockOpticalPipe.class));
        assertFalse(BlockPipe.LookDescription.PLACED.get(OwnRenderer.class));
        assertFalse(BlockPipe.LookDescription.PLACED.get(OwnOpticalRenderer.class));
    }

    private static class OwnOpticalRenderer extends BlockOpticalPipe {

        OwnOpticalRenderer() {
            super(OpticalPipeType.NORMAL);
        }

        @Override
        public PipeRenderer getPipeRenderer() {
            return null;
        }
    }

    @Test
    void anAddonPipeThatAddsNoDrawingOfItsOwnDrawsAsTheOneItExtends() {
        assertTrue(describes(Plain.class));
        assertTrue(BlockPipe.LookDescription.PLACED.get(Plain.class));
    }

    @Test
    void anAddonPipeWithItsOwnRendererDoesNotTakeItsParentsLook() {
        assertFalse(describes(OwnRenderer.class));
        assertFalse(describes(BelowOwnRenderer.class));
    }

    @Test
    void anAddonPipeThatDescribesItsItemDoes() {
        assertTrue(describes(OwnBoth.class));
        assertTrue(describes(BelowOwnBoth.class));
        assertTrue(describes(DescribedAfterRenderer.class));
    }

    @Test
    void aRendererBelowTheDescriptionUndoesIt() {
        assertFalse(describes(RendererBelowDescription.class));
    }

    private static class Plain extends BlockFluidPipe {

        Plain(MaterialRegistry registry) {
            super(FluidPipeType.NORMAL, registry);
        }
    }

    private static class OwnRenderer extends BlockFluidPipe {

        OwnRenderer(MaterialRegistry registry) {
            super(FluidPipeType.NORMAL, registry);
        }

        @Override
        public PipeRenderer getPipeRenderer() {
            return null;
        }
    }

    private static class BelowOwnRenderer extends OwnRenderer {

        BelowOwnRenderer(MaterialRegistry registry) {
            super(registry);
        }
    }

    private static class OwnBoth extends OwnRenderer {

        OwnBoth(MaterialRegistry registry) {
            super(registry);
        }

        @Override
        public PipeRenderer getPipeRenderer() {
            return null;
        }

        @Override
        protected void describeItemLook(
                ItemStack stack, FluidPipeType type, Material material, PipeLookState.Look look) {}
    }

    private static class BelowOwnBoth extends OwnBoth {

        BelowOwnBoth(MaterialRegistry registry) {
            super(registry);
        }
    }

    private static class DescribedAfterRenderer extends OwnRenderer {

        DescribedAfterRenderer(MaterialRegistry registry) {
            super(registry);
        }

        @Override
        protected void describeItemLook(
                ItemStack stack, FluidPipeType type, Material material, PipeLookState.Look look) {}
    }

    private static class RendererBelowDescription extends DescribedAfterRenderer {

        RendererBelowDescription(MaterialRegistry registry) {
            super(registry);
        }

        @Override
        public PipeRenderer getPipeRenderer() {
            return null;
        }
    }
}
