package gregtech.api.cover;

import codechicken.lib.render.CCRenderState;
import codechicken.lib.render.pipeline.ColourMultiplier;
import codechicken.lib.render.pipeline.IVertexOperation;
import codechicken.lib.vec.Cuboid6;
import codechicken.lib.vec.Matrix4;
import gregtech.api.block.hit.HitShape;
import gregtech.api.util.GTUtility;
import gregtech.client.utils.RenderUtil;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ITickable;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public interface CoverHolder extends CoverableView {

    /**
     * Add a cover to the CoverHolder
     *
     * @param side  the side to add the cover to
     * @param cover the cover to add
     */
    void addCover(@NotNull EnumFacing side, @NotNull Cover cover);

    /**
     * @param side the side to check
     * @return if the cover can be added at the side
     */
    boolean canPlaceCoverOnSide(@NotNull EnumFacing side);

    /**
     * @return if it is possible to attach any cover at all
     */
    boolean acceptsCovers();

    /**
     * Should call {@link #dropCover(EnumFacing)}.
     *
     * @param side the side to remove a cover from
     */
    void removeCover(@NotNull EnumFacing side);

    /**
     * Drop all attached covers on the ground
     */
    default void dropAllCovers() {
        for (EnumFacing side : EnumFacing.VALUES) {
            dropCover(side);
        }
    }

    /**
     * Drop a cover on the ground
     *
     * @param side the side the cover is attached to
     */
    default void dropCover(@NotNull EnumFacing side) {
        Cover cover = getCoverAtSide(side);
        if (cover == null) return;
        List<ItemStack> drops = cover.getDrops();
        cover.onRemoval();
        for (ItemStack dropStack : drops) {
            Block.spawnAsEntity(getWorld(), getPos(), dropStack);
        }
    }

    /**
     * Updates all covers. Should be called every tick.
     */
    default void updateCovers() {
        for (EnumFacing facing : EnumFacing.VALUES) {
            Cover cover = getCoverAtSide(facing);
            if (cover instanceof ITickable tickable) {
                tickable.update();
            }
        }
    }

    /**
     * Publishes what the facades on this holder show ({@link ShownFaces}) for renderers, which ask from any thread. The
     * holder does it whenever its covers change; a cover whose shown state changes while attached asks for it.
     */
    default void publishShownFaces() {}

    void writeCustomData(int discriminator, @NotNull Consumer<@NotNull PacketBuffer> buf);

    /**
     * It is used to render cover's baseplate if this CoverHolder is not full block length.
     * Also used to check whether cover placement is possible on a side, because a cover cannot be placed if the
     * collision boxes of the Holder and its plate overlap.
     * If zero, it is expected that machine is full block and plate doesn't need to be rendered.
     *
     * @return the cover plate thickness.
     */
    double getCoverPlateThickness();

    /**
     * @return if the back side of covers should be rendered
     */
    boolean shouldRenderCoverBackSides();

    /**
     * @return the painting color used for rendering
     */
    @SideOnly(Side.CLIENT)
    int getPaintingColorForRendering();

    @SideOnly(Side.CLIENT)
    default void renderCovers(
            @NotNull CCRenderState renderState, @NotNull Matrix4 translation, @NotNull BlockRenderLayer layer) {
        renderState.lightMatrix.locate(getWorld(), getPos());
        renderCovers(renderState, translation, layer, renderState.lightMatrix);
    }

    /**
     * Draws the covers with a light stage of the caller's: the world's light matrix where they are drawn into the
     * world, or a stage that leaves light to the game where they are captured into a model.
     */
    @SideOnly(Side.CLIENT)
    default void renderCovers(
            @NotNull CCRenderState renderState,
            @NotNull Matrix4 translation,
            @NotNull BlockRenderLayer layer,
            @NotNull IVertexOperation light) {
        IVertexOperation[] platePipeline = {
            light, new ColourMultiplier(GTUtility.convertRGBtoOpaqueRGBA_CL(getPaintingColorForRendering()))
        };
        IVertexOperation[] coverPipeline = {light};

        for (EnumFacing sideFacing : EnumFacing.values()) {
            Cover cover = getCoverAtSide(sideFacing);
            if (cover == null) continue;
            renderCoverAtSide(cover, sideFacing, renderState, translation, layer, platePipeline, coverPipeline);
        }
    }

    /**
     * Draws one cover, with its plate, as {@link #renderCovers} draws each in turn.
     *
     * @param platePipeline what the plate is drawn with: the light stage and the holder's colour
     * @param coverPipeline what the cover is drawn with: the light stage
     */
    @SideOnly(Side.CLIENT)
    default void renderCoverAtSide(
            @NotNull Cover cover,
            @NotNull EnumFacing sideFacing,
            @NotNull CCRenderState renderState,
            @NotNull Matrix4 translation,
            @NotNull BlockRenderLayer layer,
            IVertexOperation @NotNull [] platePipeline,
            IVertexOperation @NotNull [] coverPipeline) {
        double coverPlateThickness = getCoverPlateThickness();
        Cuboid6 plateBox = CoverUtil.getCoverPlateBox(sideFacing, coverPlateThickness);

        if (cover.canRenderInLayer(layer) && coverPlateThickness > 0) {
            renderState.preRenderWorld(getWorld(), getPos());
            cover.renderCoverPlate(renderState, translation, platePipeline, plateBox, layer);
        }

        if (cover.canRenderInLayer(layer)) {
            cover.renderCover(
                    renderState, RenderUtil.adjustTrans(translation, sideFacing, 2), coverPipeline, plateBox, layer);
            if (coverPlateThickness == 0.0 && shouldRenderCoverBackSides() && cover.canRenderBackside()) {
                // machine is full block, but still not opaque - render cover on the back side too
                Matrix4 backTranslation = translation.copy();
                if (sideFacing.getAxis().isVertical()) {
                    RenderUtil.REVERSE_VERTICAL_ROTATION.apply(backTranslation);
                } else {
                    RenderUtil.REVERSE_HORIZONTAL_ROTATION.apply(backTranslation);
                }
                backTranslation.translate(-sideFacing.getXOffset(), -sideFacing.getYOffset(), -sideFacing.getZOffset());
                cover.renderCover(renderState, backTranslation, coverPipeline, plateBox, layer); // may need to
                // translate the
                // layer here as
                // well
            }
        }
    }

    /**
     * Adds the plate of each cover, in the order of the faces, to a block's shapes, where this holder gives covers a
     * plate. Each names the face of its cover. The boxes are in the block's own coordinates.
     */
    default void addCoverShapes(@NotNull List<? super HitShape> shapes) {
        double plateThickness = getCoverPlateThickness();
        if (plateThickness > 0.0) {
            for (EnumFacing side : EnumFacing.VALUES) {
                if (getCoverAtSide(side) != null) {
                    shapes.add(CoverUtil.getCoverPlateShape(side, plateThickness));
                }
            }
        }
    }

    @Override
    default boolean hasCapability(@NotNull Capability<?> capability, @Nullable EnumFacing facing) {
        return getCapability(capability, facing) != null;
    }
}
