package gregtech.client.renderer.look;

import dev.orthlib.client.mesh.ItemTransforms;
import dev.orthlib.client.mesh.PlateProjection;
import gregtech.api.items.metaitem.MetaItem;
import gregtech.client.utils.ItemRenderCompat;
import gregtech.client.utils.RenderUtil;
import gregtech.common.covers.facade.FacadeHelper;
import gregtech.common.items.behaviors.FacadeItem;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.vecmath.Matrix4f;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.EntityRenderer;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.block.model.ItemCameraTransforms;
import net.minecraft.client.renderer.block.model.ItemCameraTransforms.TransformType;
import net.minecraft.client.renderer.block.model.ItemOverrideList;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.renderer.vertex.VertexFormat;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;
import net.minecraftforge.client.ForgeHooksClient;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.apache.commons.lang3.tuple.Pair;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The facade item's model, and the plate of a block as a facade shows it, {@link #plate}. On every draw it takes the
 * stack a pattern stands for, has the game resolve the item model of the facade's block, with that model's overrides
 * and the world and holder it is drawn for, and reads the item colours of its tinted faces. The plate, that model's
 * faces projected onto a cover plate, the item's on the north side, is kept under the model, the colours, the side and
 * the thickness. For each block state the last {@value #RECENT} distinct pairs of model and colours are remembered,
 * with the tint slots of each model, and a plate is kept only when its pair is among them already: the variants of one
 * block shown side by side are kept, while a block whose model is a new object, or whose colour is a new one, on every
 * draw is projected every time and fills nothing. A block that throws while it is read or drawn draws the missing
 * model.
 */
@SideOnly(Side.CLIENT)
public final class FacadeItemModel implements IBakedModel {

    public static final FacadeItemModel INSTANCE = new FacadeItemModel(new ItemLooks.Failures(), new Game());

    /** The plates kept at most, the least recently used going first. */
    static final int BOUND = 256;

    /** The pairs of model and colours remembered for one block state. */
    static final int RECENT = 4;

    private static final EnumFacing ITEM_SIDE = EnumFacing.NORTH;
    private static final double ITEM_THICKNESS = 2.0 / 16;
    private static final float SCALE = 1.05F;

    /** The plates made since the game began. A test reads it. */
    static long built;

    /** Where a facade's block, its model and its colours come from. */
    interface Source {

        /** @return the block of the facade this stack is, or null where it is no facade */
        @Nullable
        ItemStack block(@NotNull ItemStack stack);

        @NotNull
        IBakedModel model(@NotNull ItemStack block, @Nullable World world, @Nullable EntityLivingBase holder);

        /** @return the item colour of the stack's tint slot, {@code 0xRRGGBB} */
        int colour(@NotNull ItemStack block, int tint);

        @NotNull
        IBakedModel missing();

        @NotNull
        TextureAtlasSprite particle();
    }

    private final ItemLooks.Failures failures;
    private final Source source;
    private final Map<PlateKey, Plate> plates = new LinkedHashMap<>(16, 0.75f, true) {

        @Override
        protected boolean removeEldestEntry(Map.Entry<PlateKey, Plate> eldest) {
            return size() > BOUND;
        }
    };
    // the last pairs seen of each state, the latest first
    private final Map<IBlockState, Pairing[]> recent = new HashMap<>();
    // what a kept plate is looked up with, so that a draw makes no key
    private final PlateKey wanted = new PlateKey();
    // the tints read on this draw, kept for the next one
    private int[] scratch = new int[8];

    private final ItemOverrideList overrides = new ItemOverrideList(List.of()) {

        @Override
        public @NotNull IBakedModel handleItemState(
                @NotNull IBakedModel original,
                @NotNull ItemStack stack,
                @Nullable World world,
                @Nullable EntityLivingBase entity) {
            return resolve(stack, world, entity);
        }
    };

    FacadeItemModel(ItemLooks.Failures failures, Source source) {
        this.failures = failures;
        this.source = source;
    }

    /** Drops the plates and logs failures again: the models have been baked anew, as on a resource reload. */
    public synchronized void forget() {
        plates.clear();
        recent.clear();
        failures.clear();
    }

    synchronized int size() {
        return plates.size();
    }

    /**
     * The plate of a block as a facade shows it on a side: its item model's faces fitted to a slab of that thickness
     * lying on the side, which is then centred on the block's middle, scaled by 1.05 and tinted by its item colours.
     * The quads are in the block's own coordinates, lit as an item's, and can be drawn as an item model's quads with the
     * block texture atlas bound. Plates are kept and dropped as the facade item's are, the side and thickness telling
     * them apart. A block that throws gives the missing model's quads and one log entry until the next reload.
     *
     * @param block     the block's item
     * @param side      the face the slab lies on
     * @param thickness how far the slab reaches into the block, above 0 and at most 1
     * @param world     the world the block's item model is resolved for, if any
     * @param holder    the entity it is resolved for, if any
     * @return the quads, a list that cannot be modified
     * @throws IllegalArgumentException for any other thickness
     */
    public synchronized @NotNull List<BakedQuad> plate(
            @NotNull ItemStack block,
            @NotNull EnumFacing side,
            double thickness,
            @Nullable World world,
            @Nullable EntityLivingBase holder) {
        Objects.requireNonNull(block);
        Objects.requireNonNull(side);
        if (!(thickness > 0 && thickness <= 1)) {
            throw new IllegalArgumentException("Plate thickness outside (0, 1]: " + thickness);
        }
        try {
            return kept(block, side, thickness, world, holder).quads;
        } catch (RuntimeException | LinkageError e) {
            failures.report(id(block, block), e);
            return List.copyOf(faces(source.missing()));
        }
    }

    /** @return the plate of the facade this stack is, or stands for as a pattern; it never throws */
    private synchronized IBakedModel resolve(
            ItemStack stack, @Nullable World world, @Nullable EntityLivingBase holder) {
        ItemStack block = null;
        // no lambda as in Failures.contain: it would be a new object on every draw
        try {
            block = source.block(stack);
            return block == null ? this : kept(block, ITEM_SIDE, ITEM_THICKNESS, world, holder);
        } catch (RuntimeException | LinkageError e) {
            failures.report(id(stack, block), e);
            return source.missing();
        }
    }

    /** The block a failure is reported under: the one read, else the one the facade's tag names. */
    private static Object id(ItemStack stack, @Nullable ItemStack block) {
        if (block != null) {
            ResourceLocation name = block.getItem().getRegistryName();
            return name == null ? block.getItem() : name;
        }
        NBTTagCompound tag = stack.getTagCompound();
        String name = tag == null ? "" : tag.getCompoundTag("Facade").getString("id");
        // a stack that names no block, as a pattern does: reported under its own item
        return name.isEmpty() ? String.valueOf(stack.getItem().getRegistryName()) : new ResourceLocation(name);
    }

    private Plate kept(
            ItemStack block,
            EnumFacing side,
            double thickness,
            @Nullable World world,
            @Nullable EntityLivingBase holder) {
        IBlockState state = FacadeHelper.lookupBlockForItem(block);
        IBakedModel model = source.model(block, world, holder);
        Pairing[] pairs = recent.get(state);
        if (pairs == null) recent.put(state, pairs = new Pairing[RECENT]);

        // one model answers the same quads, so the slots of a pair of it are its slots
        Pairing known = null;
        for (int i = 0; i < RECENT && known == null; i++) {
            if (pairs[i] != null && pairs[i].model == model) known = pairs[i];
        }
        int length = known == null ? readTints(block, model) : readColours(block, known.tints);

        int at = -1;
        for (int i = 0; i < RECENT && known != null && at < 0; i++) {
            if (pairs[i] != null && pairs[i].is(model, scratch, length)) at = i;
        }
        boolean again = at >= 0;
        Pairing pair = again ? pairs[at] : new Pairing(model, Arrays.copyOf(scratch, length));
        // the latest first, the oldest dropping off the end
        System.arraycopy(pairs, 0, pairs, 1, again ? at : RECENT - 1);
        pairs[0] = pair;

        wanted.set(pair, side, thickness);
        Plate plate = plates.get(wanted);
        if (plate == null) {
            built++;
            plate = new Plate(project(faces(model), side, thickness, pair.tints), source.particle());
            if (again) plates.put(new PlateKey(wanted), plate);
        }
        wanted.set(null, side, thickness);
        return plate;
    }

    /**
     * Writes each tint slot of the model's faces into the scratch array, followed by its colour, in the order the faces
     * name them.
     *
     * @return how much of the array was written
     */
    private int readTints(ItemStack block, IBakedModel model) {
        int length = addTints(0, block, model.getQuads(null, null, 0));
        for (EnumFacing face : EnumFacing.VALUES) {
            length = addTints(length, block, model.getQuads(null, face, 0));
        }
        return length;
    }

    private int addTints(int length, ItemStack block, List<BakedQuad> quads) {
        for (int i = 0; i < quads.size(); i++) {
            BakedQuad quad = quads.get(i);
            if (!quad.hasTintIndex() || holds(scratch, length, quad.getTintIndex())) continue;
            if (length == scratch.length) scratch = Arrays.copyOf(scratch, 2 * length);
            scratch[length++] = quad.getTintIndex();
            scratch[length++] = source.colour(block, quad.getTintIndex());
        }
        return length;
    }

    /** As {@link #readTints}, for slots already known: the colours are read anew. */
    private int readColours(ItemStack block, int[] tints) {
        if (scratch.length < tints.length) scratch = new int[tints.length];
        for (int i = 0; i < tints.length; i += 2) {
            scratch[i] = tints[i];
            scratch[i + 1] = source.colour(block, tints[i]);
        }
        return tints.length;
    }

    private static boolean holds(int[] tints, int length, int slot) {
        for (int i = 0; i < length; i += 2) {
            if (tints[i] == slot) return true;
        }
        return false;
    }

    private static List<BakedQuad> faces(IBakedModel model) {
        List<BakedQuad> quads = new ArrayList<>(model.getQuads(null, null, 0));
        for (EnumFacing face : EnumFacing.VALUES) {
            quads.addAll(model.getQuads(null, face, 0));
        }
        return quads;
    }

    private static List<BakedQuad> project(List<BakedQuad> quads, EnumFacing side, double thickness, int[] tints) {
        List<BakedQuad> projected = PlateProjection.project(quads, side, thickness);
        // the slab's middle, on the side's axis, is moved to the block's, as the plate is scaled about the block's
        // corner
        float shift = side.getAxisDirection() == EnumFacing.AxisDirection.NEGATIVE
                ? 0.5F - (float) (thickness / 2)
                : (float) (thickness / 2) - 0.5F;
        int axis = side.getAxis().ordinal();
        List<BakedQuad> plate = new ArrayList<>(projected.size());
        for (BakedQuad quad : projected) {
            int colour = 0xFFFFFF;
            // a wall of the projection has lost its tint
            if (quad.hasTintIndex()) {
                for (int i = 0; i < tints.length; i += 2) {
                    if (tints[i] == quad.getTintIndex()) colour = tints[i + 1];
                }
            }
            plate.add(finished(quad, axis, shift, colour));
        }
        return plate;
    }

    /**
     * The quad centred and scaled, its tint written into its vertices, lit like every other face and in a format of a
     * normal and no lightmap: a plate is one draw, also of a block whose faces are unshaded or glow.
     */
    private static BakedQuad finished(BakedQuad quad, int depth, float shift, int rgb) {
        VertexFormat format = quad.getFormat();
        int stride = format.getIntegerSize();
        int[] data = quad.getVertexData().clone();
        for (int v = 0; v < 4; v++) {
            int at = v * stride;
            for (int axis = 0; axis < 3; axis++) {
                float position = Float.intBitsToFloat(data[at + axis]) * SCALE + (axis == depth ? shift : 0);
                data[at + axis] = Float.floatToRawIntBits(position);
            }
            if (format.hasColor()) {
                int word = at + format.getColorOffset() / 4;
                data[word] = tinted(data[word], rgb);
            }
        }
        BakedQuad finished = new BakedQuad(data, -1, quad.getFace(), quad.getSprite(), true, format);
        // without a normal the game cannot light it as an item, and with a lightmap it would light it apart
        return format.hasNormal() && !format.hasUvOffset(1) ? finished : withNormal(finished);
    }

    private static BakedQuad withNormal(BakedQuad quad) {
        VertexFormat from = quad.getFormat();
        VertexFormat to = DefaultVertexFormats.ITEM;
        int stride = from.getIntegerSize();
        int[] data = quad.getVertexData();
        float[][] p = new float[4][3];
        for (int v = 0; v < 4; v++) {
            for (int axis = 0; axis < 3; axis++) {
                p[v][axis] = Float.intBitsToFloat(data[v * stride + axis]);
            }
        }
        float ax = p[2][0] - p[0][0], ay = p[2][1] - p[0][1], az = p[2][2] - p[0][2];
        float bx = p[3][0] - p[1][0], by = p[3][1] - p[1][1], bz = p[3][2] - p[1][2];
        float x = ay * bz - az * by, y = az * bx - ax * bz, z = ax * by - ay * bx;
        float length = (float) Math.sqrt(x * x + y * y + z * z);
        int normal = packed(x / length) | packed(y / length) << 8 | packed(z / length) << 16;

        int toStride = to.getIntegerSize();
        int[] out = new int[toStride * 4];
        for (int v = 0; v < 4; v++) {
            int at = v * stride;
            int target = v * toStride;
            System.arraycopy(data, at, out, target, 3);
            out[target + to.getColorOffset() / 4] = from.hasColor() ? data[at + from.getColorOffset() / 4] : -1;
            System.arraycopy(data, at + from.getUvOffsetById(0) / 4, out, target + to.getUvOffsetById(0) / 4, 2);
            out[target + to.getNormalOffset() / 4] = normal;
        }
        return new BakedQuad(out, -1, quad.getFace(), quad.getSprite(), true, to);
    }

    /** A vertex colour, red in its low byte, multiplied by {@code 0xRRGGBB} as the game multiplies a tint. */
    private static int tinted(int colour, int rgb) {
        return colour & 0xFF000000
                | ((colour >> 16 & 0xFF) * (rgb & 0xFF) / 255) << 16
                | ((colour >> 8 & 0xFF) * (rgb >> 8 & 0xFF) / 255) << 8
                | (colour & 0xFF) * (rgb >> 16 & 0xFF) / 255;
    }

    private static int packed(float component) {
        return (int) (component * 127) & 0xFF;
    }

    @Override
    public @NotNull List<BakedQuad> getQuads(@Nullable IBlockState state, @Nullable EnumFacing side, long rand) {
        return List.of();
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

    /** A block's model, by identity, and its tints. */
    private static final class Pairing {

        private final IBakedModel model;
        private final int[] tints;

        Pairing(IBakedModel model, int[] tints) {
            this.model = model;
            this.tints = tints;
        }

        /** Whether this is the pair of the model and the first {@code length} of these tints. */
        boolean is(IBakedModel model, int[] tints, int length) {
            return this.model == model && Arrays.equals(this.tints, 0, this.tints.length, tints, 0, length);
        }
    }

    /** What a plate is kept under: a pair's model, by identity, and tints, with the side and thickness. */
    private static final class PlateKey {

        private IBakedModel model;
        private int[] tints;
        private EnumFacing side;
        private double thickness;

        PlateKey() {}

        PlateKey(PlateKey of) {
            model = of.model;
            tints = of.tints;
            side = of.side;
            thickness = of.thickness;
        }

        /** Holds a pair's plate on a side; with no pair it holds nothing, so that no model is kept from a reload. */
        void set(@Nullable Pairing pair, EnumFacing side, double thickness) {
            model = pair == null ? null : pair.model;
            tints = pair == null ? null : pair.tints;
            this.side = side;
            this.thickness = thickness;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof PlateKey that
                    && model == that.model
                    && side == that.side
                    && thickness == that.thickness
                    && Arrays.equals(tints, that.tints);
        }

        @Override
        public int hashCode() {
            int hash = System.identityHashCode(model) * 31 + Arrays.hashCode(tints);
            return (hash * 31 + side.ordinal()) * 31 + Double.hashCode(thickness);
        }
    }

    /** One finished plate. */
    private static final class Plate implements IBakedModel {

        private final List<BakedQuad> quads;
        private final TextureAtlasSprite particle;
        // the game makes a view's matrix from the transforms anew each time it is asked: a kept plate is asked once
        @SuppressWarnings("unchecked")
        private final Pair<? extends IBakedModel, Matrix4f>[] views = new Pair[TransformType.values().length];

        Plate(List<BakedQuad> quads, TextureAtlasSprite particle) {
            this.quads = List.copyOf(quads);
            this.particle = particle;
        }

        @Override
        public @NotNull List<BakedQuad> getQuads(@Nullable IBlockState state, @Nullable EnumFacing side, long rand) {
            return side == null ? quads : List.of();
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
        public @NotNull TextureAtlasSprite getParticleTexture() {
            return particle;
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

        @Override
        public @NotNull Pair<? extends IBakedModel, Matrix4f> handlePerspective(@NotNull TransformType view) {
            Pair<? extends IBakedModel, Matrix4f> pair = views[view.ordinal()];
            if (pair == null) views[view.ordinal()] = pair = ForgeHooksClient.handlePerspective(this, view);
            return pair;
        }
    }

    private static final class Game implements Source {

        @Override
        public @Nullable ItemStack block(@NotNull ItemStack stack) {
            ItemStack facade = ItemRenderCompat.getRepresentedStack(stack);
            return facade.getItem() instanceof MetaItem<?> ? FacadeItem.getFacadeStack(facade) : null;
        }

        @Override
        public @NotNull IBakedModel model(
                @NotNull ItemStack block, @Nullable World world, @Nullable EntityLivingBase holder) {
            return Minecraft.getMinecraft().getRenderItem().getItemModelWithOverrides(block, world, holder);
        }

        @Override
        public int colour(@NotNull ItemStack block, int tint) {
            int colour = Minecraft.getMinecraft().getItemColors().colorMultiplier(block, tint);
            return (EntityRenderer.anaglyphEnable ? TextureUtil.anaglyphColor(colour) : colour) & 0xFFFFFF;
        }

        @Override
        public @NotNull IBakedModel missing() {
            return Minecraft.getMinecraft()
                    .getRenderItem()
                    .getItemModelMesher()
                    .getModelManager()
                    .getMissingModel();
        }

        @Override
        public @NotNull TextureAtlasSprite particle() {
            return RenderUtil.getMissingSprite();
        }
    }
}
