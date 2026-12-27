package gregtech.client.renderer.look;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gregtech.Bootstrap;
import gregtech.api.util.world.DummyWorld;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.block.model.ItemOverrideList;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.renderer.vertex.VertexFormat;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityArmorStand;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumFacing;
import net.minecraft.world.World;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** What a facade's plate is kept under, when it is kept and what a block model that throws leaves. */
class FacadeItemModelTest {

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
    }

    private final List<Object> logged = new ArrayList<>();
    private final Source source = new Source();
    private final FacadeItemModel facade =
            new FacadeItemModel(new ItemLooks.Failures((id, failure) -> logged.add(id)), source);
    private final ItemStack stone = new ItemStack(Blocks.STONE);

    @Test
    void aPlateIsKeptOnceItsPairIsSeenAgain() {
        IBakedModel first = draw(stone);
        assertEquals(0, facade.size(), "seen once");
        IBakedModel second = draw(stone);
        assertNotSame(first, second);
        assertEquals(1, facade.size());
        assertSame(second, draw(stone));
    }

    @Test
    void twoModelsOfOneStateDrawnAlternatelyKeepBoth() {
        Model one = new Model(0xFFFFFFFF, -1), two = new Model(0xFFFFFFFF, -1);
        long before = FacadeItemModel.built;
        List<IBakedModel> plates = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            source.model = () -> one;
            plates.add(draw(stone));
            source.model = () -> two;
            plates.add(draw(stone));
        }
        assertEquals(2, facade.size());
        // each once unkept and once kept
        assertEquals(4, FacadeItemModel.built - before);
        assertSame(plates.get(2), plates.get(18));
        assertSame(plates.get(3), plates.get(19));
        assertNotSame(plates.get(2), plates.get(3));
    }

    @Test
    void aModelThatIsNewEveryTimeFillsNothing() {
        source.model = () -> new Model(0xFFFFFFFF, -1);
        for (int i = 0; i < 100; i++) draw(stone);
        assertEquals(0, facade.size());
    }

    @Test
    void aFifthPairPushesOutTheOldest() {
        List<Model> models = new ArrayList<>();
        for (int i = 0; i <= FacadeItemModel.RECENT; i++) models.add(new Model(0xFFFFFFFF, -1));
        for (int round = 0; round < 3; round++) {
            for (Model model : models) {
                source.model = () -> model;
                draw(stone);
            }
        }
        assertEquals(0, facade.size());
    }

    @Test
    void aColourNewOnEveryDrawLeavesAnotherBlocksPlate() {
        ItemStack planks = new ItemStack(Blocks.PLANKS);
        draw(planks);
        IBakedModel kept = draw(planks);
        source.model = () -> source.tinted;
        for (int i = 0; i < 300; i++) {
            source.colour = i;
            draw(stone);
        }
        assertEquals(1, facade.size());
        source.model = () -> source.plain;
        assertSame(kept, draw(planks));
    }

    @Test
    void anotherColourIsAnotherPlate() {
        source.model = () -> source.tinted;
        source.colour = 0x800000;
        draw(stone);
        IBakedModel red = draw(stone);
        assertSame(red, draw(stone));
        source.colour = 0x000080;
        IBakedModel blue = draw(stone);
        assertNotSame(red, blue);
        // a vertex colour has red in its low byte
        assertEquals(0xFF000080, colour(red));
        assertEquals(0xFF800000, colour(blue));
        source.colour = 0x800000;
        assertSame(red, draw(stone), "kept under its own colour");
    }

    @Test
    void anotherModelIsAnotherPlate() {
        Model one = new Model(0xFFFFFFFF, -1), two = new Model(0xFFFFFFFF, -1);
        source.model = () -> one;
        draw(stone);
        IBakedModel first = draw(stone);
        source.model = () -> two;
        assertNotSame(first, draw(stone));
        source.model = () -> one;
        assertSame(first, draw(stone));
    }

    @Test
    void thePlateIsCentredAndScaled() {
        BakedQuad quad = draw(stone).getQuads(null, null, 0).get(0);
        int far = 2 * quad.getFormat().getIntegerSize();
        assertEquals(0.4375F, Float.intBitsToFloat(quad.getVertexData()[2]), 1e-6F, "the north face, moved");
        assertEquals(1.05F, Float.intBitsToFloat(quad.getVertexData()[far]), 1e-6F, "and scaled");
        assertEquals(1.05F, Float.intBitsToFloat(quad.getVertexData()[far + 1]), 1e-6F);
    }

    @Test
    void anUnshadedFaceWithALightmapIsLitAsAnyOther() {
        source.model = () -> new Model(0xFFFFFFFF, -1, DefaultVertexFormats.BLOCK, false);
        BakedQuad quad = draw(stone).getQuads(null, null, 0).get(0);
        assertTrue(quad.shouldApplyDiffuseLighting());
        assertSame(DefaultVertexFormats.ITEM, quad.getFormat());
    }

    @Test
    void theCacheStaysWithinItsBoundAndForgetEmptiesIt() {
        source.model = () -> source.tinted;
        for (int i = 0; i < 300; i++) {
            source.colour = i;
            draw(stone);
            draw(stone);
        }
        assertEquals(FacadeItemModel.BOUND, facade.size());
        facade.forget();
        assertEquals(0, facade.size());
        draw(stone);
        assertEquals(0, facade.size(), "what was seen is forgotten too");
    }

    @Test
    void aModelThatThrowsDrawsTheMissingModelAndIsLoggedOnceForEachBlock() {
        source.model = () -> {
            throw new IllegalStateException("broken");
        };
        for (int i = 0; i < 100; i++) assertSame(source.missing, draw(stone));
        assertSame(source.missing, draw(new ItemStack(Blocks.PLANKS)));
        assertEquals("[minecraft:stone, minecraft:planks]", logged.toString());

        source.model = () -> source.plain;
        assertNotSame(source.missing, draw(stone), "the next draw is unharmed");

        facade.forget();
        source.model = () -> {
            throw new NoClassDefFoundError("addon");
        };
        draw(stone);
        assertEquals(3, logged.size(), "logged again after a reload");
    }

    @Test
    void aBlockThatThrowsWhileItIsReadDrawsTheMissingModelAndIsLoggedOnce() {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setTag("Facade", new ItemStack(Blocks.GLASS).writeToNBT(new NBTTagCompound()));
        ItemStack broken = new ItemStack(Blocks.PLANKS);
        broken.setTagCompound(tag);
        source.block = stack -> {
            if (stack == broken) throw new IllegalStateException("addon");
            return stack;
        };
        for (int i = 0; i < 100; i++) assertSame(source.missing, draw(broken));
        assertEquals("[minecraft:glass]", logged.toString());
        assertNotSame(source.missing, draw(stone), "the next item is unharmed");
    }

    @Test
    void aStackThatIsNoFacadeKeepsTheFacadesModel() {
        source.block = stack -> null;
        assertSame(facade, draw(stone));
    }

    @Test
    void theModelIsAskedForTheWorldAndHolderDrawnFor() {
        World world = new DummyWorld();
        EntityLivingBase holder = new EntityArmorStand(world);
        facade.getOverrides().handleItemState(facade, stone, world, holder);
        assertSame(world, source.world);
        assertSame(holder, source.holder);
    }

    /**
     * The places the old cover drawing gave the corners of a face filling the block's north side, for a slab on each
     * side: the face itself, 1/512 of the depth outside the slab kept, then the slab centred and scaled by 1.05. On
     * the sides the face stands across, it is held 1/256 inside the block's edges, but for its vertices on that side.
     */
    @Test
    void aPlateOnEachSideOfEachThicknessIsCentredAndScaled() {
        for (double thickness : new double[] {1.0 / 16, 2.0 / 16, 8.0 / 16, 1}) {
            for (EnumFacing side : EnumFacing.VALUES) {
                List<BakedQuad> quads = facade.plate(stone, side, thickness, null, null);
                assertEquals(1, quads.size());
                BakedQuad quad = quads.get(0);
                assertEquals("[]", logged.toString());
                int stride = quad.getFormat().getIntegerSize();
                double[] face = {0, 0, 0};
                for (int v = 0; v < 4; v++) {
                    float[][] corners = {{0, 0, 0}, {0, 1, 0}, {1, 1, 0}, {1, 0, 0}};
                    for (int axis = 0; axis < 3; axis++) {
                        double from = corners[v][axis];
                        if (axis == side.getAxis().ordinal()) {
                            boolean positive = side.getAxisDirection() == EnumFacing.AxisDirection.POSITIVE;
                            double low = positive ? 1 - thickness : 0, high = positive ? 1 : thickness;
                            double clamped = Math.max(low, Math.min(high, from));
                            double depth = clamped + (from - clamped) / 512;
                            face[axis] = 1.05 * depth + 0.5 - (low + high) / 2;
                        } else {
                            int depthAxis = side.getAxis().ordinal();
                            boolean positive = side.getAxisDirection() == EnumFacing.AxisDirection.POSITIVE;
                            boolean held =
                                    side.getAxis() != EnumFacing.Axis.Z && corners[v][depthAxis] != (positive ? 1 : 0);
                            face[axis] = 1.05 * (held ? Math.max(1.0 / 256, Math.min(255.0 / 256, from)) : from);
                        }
                        assertEquals(
                                face[axis],
                                Float.intBitsToFloat(quad.getVertexData()[v * stride + axis]),
                                1e-6,
                                side + " " + thickness + " vertex " + v + " axis " + axis);
                    }
                }
            }
        }
    }

    @Test
    void theItemsPlateIsTheNorthOneOfTwoSixteenths() {
        draw(stone);
        IBakedModel item = draw(stone);
        assertSame(item.getQuads(null, null, 0), facade.plate(stone, EnumFacing.NORTH, 2.0 / 16, null, null));
    }

    @Test
    void sideAndThicknessTellPlatesApart() {
        List<BakedQuad> north = plate(EnumFacing.NORTH, 0.125);
        assertNotSame(north, plate(EnumFacing.SOUTH, 0.125));
        plate(EnumFacing.NORTH, 0.5);
        // the pair was seen before them, so each is kept
        assertEquals(2, facade.size());
        assertSame(plate(EnumFacing.SOUTH, 0.125), plate(EnumFacing.SOUTH, 0.125));
        long before = FacadeItemModel.built;
        plate(EnumFacing.SOUTH, 0.125);
        plate(EnumFacing.NORTH, 0.5);
        assertEquals(0, FacadeItemModel.built - before);
    }

    @Test
    void aPlateCannotBeModified() {
        List<BakedQuad> quads = plate(EnumFacing.UP, 0.125);
        assertThrows(UnsupportedOperationException.class, () -> quads.add(quads.get(0)));
        source.model = () -> {
            throw new IllegalStateException("broken");
        };
        List<BakedQuad> missing = plate(EnumFacing.UP, 0.125);
        assertThrows(UnsupportedOperationException.class, () -> missing.add(quads.get(0)));
    }

    @Test
    void aThicknessOutsideZeroToOneIsRefused() {
        for (double thickness : new double[] {0, -0.125, 1.0001, Double.NaN, Double.POSITIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> plate(EnumFacing.UP, thickness));
        }
        assertEquals("[]", logged.toString(), "the caller's mistake, not the block's");
    }

    @Test
    void aBlockThatThrowsGivesTheMissingQuadsAndOneLogEntry() {
        source.model = () -> {
            throw new IllegalStateException("broken");
        };
        for (int i = 0; i < 100; i++) {
            assertEquals(source.missing.getQuads(null, null, 0), plate(EnumFacing.UP, 0.125));
        }
        draw(stone);
        assertEquals("[minecraft:stone]", logged.toString());
    }

    private List<BakedQuad> plate(EnumFacing side, double thickness) {
        return facade.plate(stone, side, thickness, null, null);
    }

    /** Draws a stack, which the source takes for the facade's block itself. */
    private IBakedModel draw(ItemStack stack) {
        return facade.getOverrides().handleItemState(facade, stack, null, null);
    }

    private static int colour(IBakedModel plate) {
        BakedQuad quad = plate.getQuads(null, null, 0).get(0);
        return quad.getVertexData()[quad.getFormat().getColorOffset() / 4];
    }

    private static final class Source implements FacadeItemModel.Source {

        final Model plain = new Model(0xFFFFFFFF, -1);
        final Model tinted = new Model(0xFFFFFFFF, 0);
        final IBakedModel missing = new Model(0, -1);
        Supplier<IBakedModel> model = () -> plain;
        UnaryOperator<ItemStack> block = stack -> stack;
        int colour;
        World world;
        EntityLivingBase holder;

        @Override
        public ItemStack block(ItemStack stack) {
            return block.apply(stack);
        }

        @Override
        public IBakedModel model(ItemStack block, World world, EntityLivingBase holder) {
            this.world = world;
            this.holder = holder;
            return model.get();
        }

        @Override
        public int colour(ItemStack block, int tint) {
            return colour;
        }

        @Override
        public IBakedModel missing() {
            return missing;
        }

        @Override
        public TextureAtlasSprite particle() {
            return null;
        }
    }

    /** A block model of one face, the north one, from x and z 0 to 1. */
    private static final class Model implements IBakedModel {

        // a wall of a plate takes its texture coordinates from its sprite
        private static final TextureAtlasSprite SPRITE = new TextureAtlasSprite("test") {};

        private final BakedQuad quad;

        Model(int colour, int tint) {
            this(colour, tint, DefaultVertexFormats.ITEM, true);
        }

        Model(int colour, int tint, VertexFormat format, boolean shaded) {
            int stride = format.getIntegerSize();
            int[] data = new int[stride * 4];
            float[][] corners = {{0, 0, 0}, {0, 1, 0}, {1, 1, 0}, {1, 0, 0}};
            for (int v = 0; v < 4; v++) {
                for (int axis = 0; axis < 3; axis++) {
                    data[v * stride + axis] = Float.floatToRawIntBits(corners[v][axis]);
                }
                data[v * stride + format.getColorOffset() / 4] = colour;
            }
            quad = new BakedQuad(data, tint, EnumFacing.NORTH, SPRITE, shaded, format);
        }

        @Override
        public List<BakedQuad> getQuads(IBlockState state, EnumFacing side, long rand) {
            return side == null ? List.of(quad) : List.of();
        }

        @Override
        public boolean isAmbientOcclusion() {
            return false;
        }

        @Override
        public boolean isGui3d() {
            return false;
        }

        @Override
        public boolean isBuiltInRenderer() {
            return false;
        }

        @Override
        public TextureAtlasSprite getParticleTexture() {
            return null;
        }

        @Override
        public ItemOverrideList getOverrides() {
            return ItemOverrideList.NONE;
        }
    }
}
