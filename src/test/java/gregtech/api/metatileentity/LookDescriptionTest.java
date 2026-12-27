package gregtech.api.metatileentity;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import codechicken.lib.render.CCRenderState;
import codechicken.lib.render.pipeline.IVertexOperation;
import codechicken.lib.vec.Matrix4;
import gregtech.api.look.MachineLook;
import net.minecraft.util.ResourceLocation;
import org.junit.jupiter.api.Test;

/** Which machine classes are taken at their word about what they draw, and which have their drawing captured. */
class LookDescriptionTest {

    @Test
    void aMachineThatOverridesNothingIsDescribed() {
        assertTrue(describes(Describer.class));
        assertTrue(describes(Unchanged.class));
    }

    @Test
    void aHelperOverriddenBelowTheDescriberIsCaptured() {
        assertFalse(describes(HelperOverride.class));
    }

    @Test
    void aClassThatInheritsAnOverriddenHelperIsCaptured() {
        assertFalse(describes(InheritsHelperOverride.class));
    }

    @Test
    void aRendererOverriddenBelowTheDescriberIsCaptured() {
        assertFalse(describes(RendererOverride.class));
    }

    @Test
    void describingAgainBelowTheHelperIsDescribed() {
        assertTrue(describes(DescribedAgain.class));
    }

    @Test
    void theEveryFrameDrawingDoesNotCount() {
        assertTrue(describes(EveryFrameOverride.class));
    }

    private static boolean describes(Class<? extends MetaTileEntity> type) {
        return MetaTileEntity.LookDescription.DESCRIBES.get(type);
    }

    private abstract static class Describer extends MetaTileEntity {

        Describer(ResourceLocation id) {
            super(id);
        }

        @Override
        public void describeLook(MachineLook.Builder look) {}

        protected void renderOverlays(CCRenderState renderState, Matrix4 translation, IVertexOperation[] pipeline) {}

        protected Object renderer() {
            return null;
        }
    }

    private abstract static class Unchanged extends Describer {

        Unchanged(ResourceLocation id) {
            super(id);
        }
    }

    private abstract static class HelperOverride extends Describer {

        HelperOverride(ResourceLocation id) {
            super(id);
        }

        @Override
        protected void renderOverlays(CCRenderState renderState, Matrix4 translation, IVertexOperation[] pipeline) {}
    }

    private abstract static class InheritsHelperOverride extends HelperOverride {

        InheritsHelperOverride(ResourceLocation id) {
            super(id);
        }
    }

    private abstract static class RendererOverride extends Describer {

        RendererOverride(ResourceLocation id) {
            super(id);
        }

        @Override
        protected Object renderer() {
            return null;
        }
    }

    private abstract static class DescribedAgain extends HelperOverride {

        DescribedAgain(ResourceLocation id) {
            super(id);
        }

        @Override
        public void describeLook(MachineLook.Builder look) {}
    }

    private abstract static class EveryFrameOverride extends Describer implements IFastRenderMetaTileEntity {

        EveryFrameOverride(ResourceLocation id) {
            super(id);
        }

        @Override
        public void renderMetaTileEntityFast(CCRenderState renderState, Matrix4 translation, float partialTicks) {}
    }

    @Test
    void anOptInCountsAtTheDrawingItSpeaksFor() {
        assertTrue(bakes(OptedIn.class));
        assertTrue(bakes(AddonUnchanged.class));
    }

    @Test
    void anAddonThatChangesTheDrawingIsDrawnAfreshAgain() {
        assertFalse(bakes(AddonHelper.class));
        assertFalse(bakes(AddonRenderer.class));
        assertFalse(bakes(AddonEveryFrame.class));
        assertTrue(bakes(AddonOptedAgain.class));
    }

    @Test
    void aClassThatSaysNothingIsNotBaked() {
        assertFalse(bakes(Describer.class));
        assertFalse(bakes(EveryFrameOverride.class));
    }

    @Test
    void onlyAnOverriddenEveryFrameDrawingDrawsEveryFrame() {
        assertTrue(MetaTileEntity.LookDescription.EVERY_FRAME.get(EveryFrameOverride.class));
        assertTrue(MetaTileEntity.LookDescription.EVERY_FRAME.get(AddonEveryFrame.class));
        assertFalse(MetaTileEntity.LookDescription.EVERY_FRAME.get(EveryFrameInherited.class));
        assertFalse(MetaTileEntity.LookDescription.EVERY_FRAME.get(Describer.class));
    }

    private static boolean bakes(Class<? extends MetaTileEntity> type) {
        return MetaTileEntity.LookDescription.BAKES.get(type);
    }

    private abstract static class OptedIn extends Describer {

        OptedIn(ResourceLocation id) {
            super(id);
        }

        @Override
        public boolean bakesItemDrawing() {
            return true;
        }

        @Override
        protected void renderOverlays(CCRenderState renderState, Matrix4 translation, IVertexOperation[] pipeline) {}
    }

    private abstract static class AddonUnchanged extends OptedIn {

        AddonUnchanged(ResourceLocation id) {
            super(id);
        }
    }

    private abstract static class AddonHelper extends OptedIn {

        AddonHelper(ResourceLocation id) {
            super(id);
        }

        @Override
        protected void renderOverlays(CCRenderState renderState, Matrix4 translation, IVertexOperation[] pipeline) {}
    }

    private abstract static class AddonRenderer extends OptedIn {

        AddonRenderer(ResourceLocation id) {
            super(id);
        }

        @Override
        protected Object renderer() {
            return null;
        }
    }

    private abstract static class AddonEveryFrame extends OptedIn implements IFastRenderMetaTileEntity {

        AddonEveryFrame(ResourceLocation id) {
            super(id);
        }

        @Override
        public void renderMetaTileEntityFast(CCRenderState renderState, Matrix4 translation, float partialTicks) {}
    }

    private abstract static class AddonOptedAgain extends AddonHelper {

        AddonOptedAgain(ResourceLocation id) {
            super(id);
        }

        @Override
        public boolean bakesItemDrawing() {
            return true;
        }
    }

    private abstract static class EveryFrameInherited extends Describer implements IFastRenderMetaTileEntity {

        EveryFrameInherited(ResourceLocation id) {
            super(id);
        }
    }
}
