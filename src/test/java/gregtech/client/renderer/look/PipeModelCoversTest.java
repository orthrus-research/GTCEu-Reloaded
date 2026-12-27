package gregtech.client.renderer.look;

import static org.junit.jupiter.api.Assertions.assertEquals;

import codechicken.lib.render.CCRenderState;
import codechicken.lib.vec.uv.IconTransformation;
import gregtech.Bootstrap;
import gregtech.api.cover.Cover;
import gregtech.api.cover.CoverDefinition;
import gregtech.api.look.PipeLookState;
import gregtech.api.pipenet.block.BlockPipe;
import gregtech.api.pipenet.block.IPipeType;
import gregtech.api.pipenet.tile.IPipeTile;
import gregtech.api.pipenet.tile.PipeCoverableImplementation;
import gregtech.api.unification.material.Material;
import gregtech.api.util.world.DummyWorld;
import gregtech.client.renderer.pipe.PipeRenderer;
import gregtech.client.renderer.texture.Textures;
import gregtech.common.pipelike.optical.BlockOpticalPipe;
import gregtech.common.pipelike.optical.OpticalPipeType;
import gregtech.common.pipelike.optical.tile.TileEntityOpticalPipe;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.Map;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.item.ItemStack;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.ForgeHooksClient;
import net.minecraftforge.common.property.IExtendedBlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The covers of a placed pipe that its renderer draws. */
class PipeModelCoversTest {

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
        // made with the class on a client, and the test's side is none
        if (Textures.RENDER_STATE == null) Textures.RENDER_STATE = new ThreadLocal<>();
    }

    @Test
    void aCoverOnAPipeDrawnByItsRendererIsDrawnOnce() throws ReflectiveOperationException {
        Field current = LookCatalog.class.getDeclaredField("current");
        current.setAccessible(true);
        Object before = current.get(null);
        LookCatalog.Baked baked = ItemLooksTest.bake();
        current.set(null, baked);
        try {
            DrawnBy block = new DrawnBy();
            // the pipe's own quads, and the one the cover draws in one layer
            assertEquals(quads(block, false) + 1, quads(block, true));
        } finally {
            current.set(null, before);
            baked.catalog().close();
        }
    }

    /** Every quad of the model over all layers and sides. */
    private static int quads(DrawnBy block, boolean covered) throws ReflectiveOperationException {
        Tile tile = new Tile(block);
        PipeLookState look = new PipeLookState.Look().build(0, 0, null, 0xFFFFFF, 0x3F, covered, tile);
        IBlockState state = ((IExtendedBlockState) block.getDefaultState()).withProperty(BlockPipe.LOOK, look);
        int quads = 0;
        try {
            for (BlockRenderLayer layer : BlockRenderLayer.values()) {
                ForgeHooksClient.setRenderLayer(layer);
                for (BakedQuad ignored : PipeModel.INSTANCE.getQuads(state, null, 0)) quads++;
                for (EnumFacing side : EnumFacing.VALUES) {
                    quads += PipeModel.INSTANCE.getQuads(state, side, 0).size();
                }
            }
        } finally {
            ForgeHooksClient.setRenderLayer(null);
        }
        return quads;
    }

    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, handler));
    }

    /** A tile with one cover, which draws a quad. */
    private static final class Tile extends TileEntityOpticalPipe {

        private final DrawnBy block;

        Tile(DrawnBy block) throws ReflectiveOperationException {
            this.block = block;
            // a cover plate reads the light of the world it is in
            setWorld(DummyWorld.INSTANCE);
            Field covers = PipeCoverableImplementation.class.getDeclaredField("covers");
            covers.setAccessible(true);
            // the game adds a cover only to a tile in a world
            @SuppressWarnings("unchecked")
            Map<EnumFacing, Cover> map = (Map<EnumFacing, Cover>) covers.get(getCoverableImplementation());
            map.put(EnumFacing.UP, cover());
        }

        private static Cover cover() {
            CoverDefinition definition = new CoverDefinition(
                    new ResourceLocation("gtaddon", "cover"), (d, view, side) -> null, ItemStack.EMPTY);
            return proxy(Cover.class, (self, method, args) -> switch (method.getName()) {
                case "getDefinition" -> definition;
                case "canRenderInLayer" -> args[0] == BlockRenderLayer.CUTOUT;
                case "canRenderBackside" -> false;
                case "renderCover" -> {
                    BufferBuilder buffer = ((CCRenderState) args[0]).r;
                    for (int v = 0; v < 4; v++) {
                        buffer.pos(v & 1, v >> 1, 0)
                                .color(255, 255, 255, 255)
                                .tex(0, 0)
                                .lightmap(0, 0)
                                .endVertex();
                    }
                    yield null;
                }
                default -> null;
            });
        }

        @Override
        public OpticalPipeType getPipeType() {
            return OpticalPipeType.NORMAL;
        }

        @Override
        public BlockOpticalPipe getPipeBlock() {
            return block;
        }

        @Override
        public int getPaintingColor() {
            return -1;
        }
    }

    /** An addon's pipe with a renderer of its own and no description. */
    private static final class DrawnBy extends BlockOpticalPipe {

        private final PipeRenderer renderer = new Body();

        DrawnBy() {
            super(OpticalPipeType.NORMAL);
        }

        @Override
        public PipeRenderer getPipeRenderer() {
            return renderer;
        }
    }

    private static final class Body extends PipeRenderer {

        Body() {
            super("test", new ResourceLocation("gtaddon", "test"));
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
            IconTransformation sprite = new IconTransformation(new ItemLooksTest.Sprite("body"));
            context.addOpenFaceRender(false, sprite).addSideRender(false, sprite);
        }

        @Override
        public TextureAtlasSprite getParticleTexture(IPipeType<?> type, Material material) {
            return new ItemLooksTest.Sprite("body");
        }
    }
}
