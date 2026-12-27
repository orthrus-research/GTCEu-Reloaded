package gregtech.common.metatileentities.electric;

import codechicken.lib.render.CCRenderState;
import codechicken.lib.render.pipeline.IVertexOperation;
import codechicken.lib.vec.Matrix4;
import gregtech.api.look.LookKey;
import gregtech.api.look.MachineLook;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.SimpleGeneratorMetaTileEntity;
import gregtech.api.metatileentity.interfaces.IGregTechTileEntity;
import gregtech.api.recipes.RecipeMap;
import gregtech.client.particle.VanillaParticleEffects;
import java.util.function.Function;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

public class MetaTileEntitySingleCombustion extends SimpleGeneratorMetaTileEntity {

    public MetaTileEntitySingleCombustion(
            ResourceLocation metaTileEntityId,
            RecipeMap<?> recipeMap,
            LookKey look,
            int tier,
            Function<Integer, Integer> tankScalingFunction) {
        super(metaTileEntityId, recipeMap, look, tier, tankScalingFunction);
    }

    @Override
    public MetaTileEntity createMetaTileEntity(IGregTechTileEntity tileEntity) {
        return new MetaTileEntitySingleCombustion(
                metaTileEntityId, recipeMap, look, getTier(), getTankScalingFunction());
    }

    @Override
    public boolean isValidFrontFacing(EnumFacing facing) {
        return true;
    }

    // declared here so that the class that draws the overlays is also the one that describes the machine
    @Override
    @SideOnly(Side.CLIENT)
    public void describeLook(MachineLook.Builder look) {
        super.describeLook(look);
    }

    @Override
    @SideOnly(Side.CLIENT)
    protected void describeOverlays(MachineLook.Builder look) {
        if (getFrontFacing() == EnumFacing.DOWN) {
            look.add(this.look, EnumFacing.NORTH, workable.isActive(), workable.isWorkingEnabled());
        } else if (getFrontFacing() != EnumFacing.UP) {
            super.describeOverlays(look);
        }
    }

    @Override
    @SideOnly(Side.CLIENT)
    protected void renderOverlays(CCRenderState renderState, Matrix4 translation, IVertexOperation[] pipeline) {
        if (getFrontFacing() == EnumFacing.DOWN) {
            // Trick the render into rendering on the top, as this case didn't render otherwise
            renderer()
                    .renderOrientedState(
                            renderState,
                            translation,
                            pipeline,
                            EnumFacing.NORTH,
                            workable.isActive(),
                            workable.isWorkingEnabled());
        } else if (getFrontFacing() != EnumFacing.UP) {
            // Don't render the top overlay if the facing is up, as the textures
            // would collide, otherwise render normally.
            super.renderOverlays(renderState, translation, pipeline);
        }
    }

    @SideOnly(Side.CLIENT)
    @Override
    public void randomDisplayTick() {
        if (isActive()) {
            VanillaParticleEffects.COMBUSTION_SMOKE.runEffect(this);
        }
    }
}
