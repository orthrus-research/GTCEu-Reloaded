package gregtech.client.renderer.look;

import dev.orthlib.client.mesh.ItemTransforms;
import gregtech.client.utils.RenderUtil;
import java.util.List;
import java.util.Objects;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.block.model.ItemCameraTransforms;
import net.minecraft.client.renderer.block.model.ItemOverrideList;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumFacing;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A model that stands at an item's model location and answers each stack with a model that draws it: the game asks its
 * override list on every draw, in a slot, in a hand, on the ground and inside a pattern. It has no quads of its own.
 * <p>
 * The answer to one ask keeps the stack and works nothing out until something needs its quads or its particle sprite,
 * then does so once: a renderer that asks, puts the answer aside and asks again costs nothing for the first. All else
 * the game asks first is the same for every stack. An answer has no overrides, is drawn in the game's standard block
 * poses and gives all its quads with no side, in the order they are drawn. Nothing is carried from one ask to the next.
 */
@SideOnly(Side.CLIENT)
public abstract class LookItemModel implements IBakedModel {

    private final ItemOverrideList overrides = new ItemOverrideList(List.of()) {

        @Override
        public @NotNull IBakedModel handleItemState(
                @NotNull IBakedModel original,
                @NotNull ItemStack stack,
                @Nullable World world,
                @Nullable EntityLivingBase entity) {
            return new Asked(stack);
        }
    };

    /**
     * Called the first time an answer's quads or particle sprite are needed, so possibly in the middle of the game
     * filling its shared vertex buffer, which is not to be touched.
     *
     * @return the model that draws a stack now; it never throws, for other mods ask for it too
     */
    abstract @NotNull IBakedModel model(@NotNull ItemStack stack);

    /** @return a model of these quads, which it keeps */
    static @NotNull IBakedModel drawn(@NotNull List<BakedQuad> quads, @NotNull TextureAtlasSprite particle) {
        return new Drawn(quads, particle);
    }

    @Override
    public @NotNull List<BakedQuad> getQuads(@Nullable IBlockState state, @Nullable EnumFacing side, long rand) {
        return List.of();
    }

    @Override
    public boolean isAmbientOcclusion() {
        return true;
    }

    @Override
    public boolean isGui3d() {
        return true;
    }

    @Override
    public boolean isBuiltInRenderer() {
        return false;
    }

    @Override
    public @NotNull TextureAtlasSprite getParticleTexture() {
        return RenderUtil.getMissingSprite();
    }

    @Override
    @SuppressWarnings("deprecation")
    public @NotNull ItemCameraTransforms getItemCameraTransforms() {
        return ItemTransforms.current().block();
    }

    @Override
    public @NotNull ItemOverrideList getOverrides() {
        return overrides;
    }

    /** What every answer says without its stack being looked at. */
    private abstract static class Answer implements IBakedModel {

        @Override
        public boolean isAmbientOcclusion() {
            return true;
        }

        @Override
        public boolean isGui3d() {
            return true;
        }

        @Override
        public boolean isBuiltInRenderer() {
            return false;
        }

        @Override
        @SuppressWarnings("deprecation")
        public @NotNull ItemCameraTransforms getItemCameraTransforms() {
            return ItemTransforms.current().block();
        }

        @Override
        public @NotNull ItemOverrideList getOverrides() {
            return ItemOverrideList.NONE;
        }
    }

    /** The answer to one ask: the stack until it is looked at, the model that draws it after. */
    private final class Asked extends Answer {

        private @Nullable ItemStack stack;
        private @Nullable IBakedModel model;

        Asked(@NotNull ItemStack stack) {
            this.stack = stack;
        }

        private IBakedModel resolved() {
            if (model == null) {
                model = model(Objects.requireNonNull(stack));
                stack = null;
            }
            return model;
        }

        @Override
        public @NotNull List<BakedQuad> getQuads(@Nullable IBlockState state, @Nullable EnumFacing side, long rand) {
            return resolved().getQuads(state, side, rand);
        }

        @Override
        public @NotNull TextureAtlasSprite getParticleTexture() {
            return resolved().getParticleTexture();
        }
    }

    private static final class Drawn extends Answer {

        private final List<BakedQuad> quads;
        private final TextureAtlasSprite particle;

        Drawn(List<BakedQuad> quads, TextureAtlasSprite particle) {
            this.quads = List.copyOf(quads);
            this.particle = particle;
        }

        @Override
        public @NotNull List<BakedQuad> getQuads(@Nullable IBlockState state, @Nullable EnumFacing side, long rand) {
            return side == null ? quads : List.of();
        }

        @Override
        public @NotNull TextureAtlasSprite getParticleTexture() {
            return particle;
        }
    }
}
