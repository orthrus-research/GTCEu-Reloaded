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
import java.util.function.Function;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

public class MetaTileEntitySingleTurbine extends SimpleGeneratorMetaTileEntity {

    public MetaTileEntitySingleTurbine(
            ResourceLocation metaTileEntityId,
            RecipeMap<?> recipeMap,
            LookKey look,
            int tier,
            Function<Integer, Integer> tankScalingFunction) {
        super(metaTileEntityId, recipeMap, look, tier, tankScalingFunction);
    }

    @Override
    public MetaTileEntity createMetaTileEntity(IGregTechTileEntity tileEntity) {
        return new MetaTileEntitySingleTurbine(metaTileEntityId, recipeMap, look, getTier(), getTankScalingFunction());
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
        if (getFrontFacing().getAxis() == EnumFacing.Axis.Y) {
            look.add(this.look, EnumFacing.NORTH, workable.isActive(), workable.isWorkingEnabled())
                    .add(this.look, EnumFacing.WEST, workable.isActive(), workable.isWorkingEnabled());
        } else {
            super.describeOverlays(look);
        }
    }

    @Override
    @SideOnly(Side.CLIENT)
    protected void renderOverlays(CCRenderState renderState, Matrix4 translation, IVertexOperation[] pipeline) {
        if (getFrontFacing().getAxis() == EnumFacing.Axis.Y) {
            // If facing is up or down, render the turbine on all 4 sides.
            // Turbine renderer renders front and back, so just render it on both axes.
            renderer()
                    .renderOrientedState(
                            renderState,
                            translation,
                            pipeline,
                            EnumFacing.NORTH,
                            workable.isActive(),
                            workable.isWorkingEnabled());
            renderer()
                    .renderOrientedState(
                            renderState,
                            translation,
                            pipeline,
                            EnumFacing.WEST,
                            workable.isActive(),
                            workable.isWorkingEnabled());
        } else {
            super.renderOverlays(renderState, translation, pipeline);
        }
    }
}
