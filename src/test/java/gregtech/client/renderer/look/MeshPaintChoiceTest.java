package gregtech.client.renderer.look;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.Bootstrap;
import gregtech.api.block.machines.BlockMachine;
import gregtech.api.look.MachineLook;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.util.GTUtility;
import gregtech.common.ConfigHolder;
import gregtech.common.metatileentities.electric.MetaTileEntityHull;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumFacing;
import net.minecraftforge.common.property.IExtendedBlockState;
import org.apache.commons.lang3.tuple.Pair;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Which hull a mesh machine draws, its own metal or the grey one in its paint, as a block and as an item. */
class MeshPaintChoiceTest {

    private static final String SPRITES = "gregtech:blocks/objects/macerator/";
    private static final Set<String> METAL = hulls("_mv");
    private static final Set<String> GREY = hulls("");
    /** The face inside the front opening draws a hull sprite but is never painted. */
    private static final List<String> INSIDE = List.of(SPRITES + "hull_front");

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
        TestMeshes.turnOn();
        Meshes.load(TestMeshes.classpath());
        TestMeshes.bake();
    }

    @AfterAll
    static void unbake() {
        TestMeshes.unbake();
    }

    private static Set<String> hulls(String suffix) {
        return Arrays.stream(new String[] {"hull_front", "hull_plate", "hull_side", "hull_top"})
                .map(hull -> SPRITES + hull + suffix)
                .collect(Collectors.toSet());
    }

    @Test
    void aBlockWithNoPaintOfItsOwnDrawsItsMetalWithNoTint() {
        List<BakedQuad> quads = block(ConfigHolder.DEFAULT_PAINTING_COLOR);
        assertEquals(METAL, hullsOf(quads));
        for (BakedQuad quad : quads) assertFalse(quad.hasTintIndex(), name(quad));
    }

    @Test
    void aPaintedBlockDrawsTheGreyHullTinted() {
        List<BakedQuad> quads = block(0x00FF00);
        assertEquals(GREY, hullsOf(quads));
        assertEquals(
                INSIDE,
                quads.stream()
                        .filter(quad -> GREY.contains(name(quad)) != quad.hasTintIndex())
                        .map(MeshPaintChoiceTest::name)
                        .toList());
    }

    @Test
    void anItemFollowsThePaintItsStackSaves() {
        MetaTileEntity sample = new MetaTileEntityHull(GTUtility.gregtechId("paint_choice_test"), 1);
        List<BakedQuad> plain = item(sample, null);
        assertEquals(METAL, hullsOf(plain));
        for (BakedQuad quad : plain) assertEquals(-1, colour(quad), name(quad));

        List<BakedQuad> painted = item(sample, 0x00FF00);
        assertEquals(GREY, hullsOf(painted));
        assertEquals(
                INSIDE,
                painted.stream()
                        .filter(quad -> GREY.contains(name(quad)) != (colour(quad) != -1))
                        .map(MeshPaintChoiceTest::name)
                        .toList());
        assertEquals(METAL, hullsOf(item(sample, ConfigHolder.DEFAULT_PAINTING_COLOR)), "sprayed the default colour");
    }

    @Test
    void aChangedDefaultColourDrawsAsPaint() {
        MetaTileEntity sample = new MetaTileEntityHull(GTUtility.gregtechId("paint_default_test"), 1);
        int before = ConfigHolder.client.defaultPaintingColor;
        ConfigHolder.client.defaultPaintingColor = 0x123456;
        try {
            assertEquals(GREY, hullsOf(item(sample, null)));
        } finally {
            ConfigHolder.client.defaultPaintingColor = before;
        }
        assertEquals(METAL, hullsOf(item(sample, null)));
    }

    @Test
    void theKeptItemModelOfAPaintedStackIsNotTheUnpaintedOne() throws ReflectiveOperationException {
        TextureAtlasSprite particle = new TestMeshes.Sprite("particle");
        // the game's missing sprite, which a hull answers with, needs a running game
        MetaTileEntity sample = new MetaTileEntityHull(GTUtility.gregtechId("paint_kept_test"), 1) {
            @Override
            public Pair<TextureAtlasSprite, Integer> getParticleTexture() {
                return Pair.of(particle, 0xFFFFFF);
            }
        };
        // the path a drawn item takes past its machine and look, which the model keeps its answers on
        Class<?> last = Class.forName(MachineItemModel.class.getName() + "$Last");
        Method described = MachineItemModel.class.getDeclaredMethod(
                "described", LookCatalog.Baked.class, MetaTileEntity.class, MachineLook.class, last);
        described.setAccessible(true);
        Constructor<?> fresh = last.getDeclaredConstructor();
        fresh.setAccessible(true);
        Object had = fresh.newInstance();
        List<Set<String>> drawn = new ArrayList<>();
        for (int paint : new int[] {ConfigHolder.DEFAULT_PAINTING_COLOR, 0x00FF00}) {
            IBakedModel model = (IBakedModel)
                    described.invoke(MachineItemModel.INSTANCE, LookCatalog.baked(), sample, look(paint), had);
            drawn.add(hullsOf(model.getQuads(null, null, 0)));
        }
        assertEquals(List.of(METAL, GREY), drawn);
    }

    private static MachineLook look(int paint) {
        MachineLook.Builder look = new MachineLook.Builder().colour(MachineLook.PAINT, paint);
        assertTrue(MeshLook.add(look, "macerator_mv", EnumFacing.NORTH, false, false, false, false));
        return look.build(null, false, 0x3F, 0);
    }

    private static List<BakedQuad> block(int paint) {
        MachineLook look = look(paint);
        IExtendedBlockState state = (IExtendedBlockState) Proxy.newProxyInstance(
                IExtendedBlockState.class.getClassLoader(),
                new Class<?>[] {IExtendedBlockState.class},
                (self, method, args) -> args != null && args[0] == BlockMachine.LOOK ? look : null);
        List<BakedQuad> quads = new ArrayList<>(MachineModel.INSTANCE.getQuads(state, null, 0));
        for (EnumFacing side : EnumFacing.VALUES) quads.addAll(MachineModel.INSTANCE.getQuads(state, side, 0));
        return quads;
    }

    /** The quads of an item of a stack with a saved paint colour, or none. */
    private static List<BakedQuad> item(MetaTileEntity sample, Integer paint) {
        ItemStack stack = new ItemStack(Items.IRON_INGOT);
        if (paint != null) {
            NBTTagCompound tag = new NBTTagCompound();
            tag.setInteger(MetaTileEntity.TAG_KEY_PAINTING_COLOR, paint);
            stack.setTagCompound(tag);
        }
        sample.setRenderContextStack(stack);
        return MachineItemModel.quads(LookCatalog.baked(), look(sample.getPaintingColorForRendering()));
    }

    private static Set<String> hullsOf(List<BakedQuad> quads) {
        return quads.stream()
                .map(MeshPaintChoiceTest::name)
                .filter(name -> name.startsWith(SPRITES + "hull_"))
                .collect(Collectors.toSet());
    }

    private static String name(BakedQuad quad) {
        return quad.getSprite().getIconName();
    }

    private static int colour(BakedQuad quad) {
        return quad.getVertexData()[quad.getFormat().getColorOffset() / 4];
    }
}
