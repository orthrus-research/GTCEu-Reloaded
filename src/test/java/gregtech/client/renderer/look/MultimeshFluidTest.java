package gregtech.client.renderer.look;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.Bootstrap;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** What the faces of a tank show of the fluid in it. */
class MultimeshFluidTest {

    private static final TextureAtlasSprite MISSING = new TestMeshes.Sprite("missingno");

    private static Fluid glowing, plain, bluish, still;

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
        TestMeshes.turnOn();
        Meshes.load(TestMeshes.classpath());
        glowing = fluid("multimesh_test_glowing", "gregtech:blocks/glowing", 0x80402010, 20);
        plain = fluid("multimesh_test_plain", "gregtech:blocks/plain", 0x00FF8000, 0);
        bluish = fluid("multimesh_test_bluish", "gregtech:blocks/plain", 0x000080FF, 0);
        still = fluid("multimesh_test_without", null, 0xFFFFFFFF, 0);
    }

    private static Fluid fluid(String name, String sprite, int colour, int glow) {
        ResourceLocation texture = sprite == null ? null : new ResourceLocation(sprite);
        Fluid fluid = new Fluid(name, texture, texture) {

            // asked with the stack, as a fluid whose tag changes it answers
            @Override
            public int getColor(FluidStack stack) {
                return colour;
            }

            @Override
            public int getLuminosity(FluidStack stack) {
                return glow;
            }
        };
        FluidRegistry.registerFluid(fluid);
        return fluid;
    }

    private static MultimeshFluid look(Fluid fluid) {
        return MultimeshFluid.of(new FluidStack(fluid, 1), TestMeshes.Sprite::new, MISSING);
    }

    @Test
    void theColourAndLightAreThoseOfTheStack() {
        MultimeshFluid lit = look(glowing);
        assertEquals(0x80402010, lit.colour());
        assertEquals(15, lit.light(), "no brighter than the brightest");
        assertEquals("gregtech:blocks/glowing", sprite(lit).getIconName());

        MultimeshFluid dull = look(plain);
        assertEquals(0xFFFF8000, dull.colour(), "a colour without an alpha is opaque");
        assertEquals(0, dull.light());

        assertSame(MISSING, sprite(look(still)), "a fluid without a still sprite");
    }

    private static TextureAtlasSprite sprite(MultimeshFluid fluid) {
        return fluid.casing().on(EnumFacing.UP).get(0).sprite();
    }

    @Test
    void anEmptyTankShowsNoneOfItsFacesAndTheRestOfThePartStays() {
        MultimeshRenderer.Mesh[] empty = meshes(null);
        assertEquals(1, empty.length);
        assertEquals(0, empty[0].pass());

        MultimeshRenderer.Mesh[] full = meshes(look(glowing));
        assertEquals(2, full.length);
        MultimeshRenderer.Mesh fluid = full[0].pass() == 1 ? full[0] : full[1];
        assertEquals(1, fluid.pass(), "translucent whatever the fluid's alpha");
        assertEquals(1, fluid.painted().length);
        assertFalse(fluid.painted()[0]);
        for (int v = 0; v < 4; v++) {
            // the bytes of a vertex's colour are red, green, blue and alpha, low first
            assertEquals(0x80102040, fluid.data()[v * 7 + 3], "tinted");
            assertEquals(15 << 4, fluid.data()[v * 7 + 6] & 0xFFFF, "as bright as the fluid");
        }
        MultimeshRenderer.Mesh dull = meshes(look(plain))[1];
        assertEquals(0, dull.data()[6] & 0xFFFF, "a dull fluid has no light of its own");
    }

    @Test
    void equalLooksShareTheirQuadsAndOtherColoursDoNotTintThem() {
        MultimeshCatalog catalog = MultimeshCatalogTest.bake(model(), EmissivePolicy.PLAIN);
        // the same sprite in two colours, and so the same quads underneath
        MultimeshRenderer.Mesh[] orange = meshes(catalog, look(plain));
        MultimeshRenderer.Mesh[] blue = meshes(catalog, look(bluish));
        MultimeshRenderer.Mesh[] again = meshes(catalog, look(plain));
        assertEquals(0xFF0080FF, colour(orange), "red, green, blue and alpha, low first");
        assertEquals(0xFFFF8000, colour(blue));
        assertArrayEquals(orange[0].data(), again[0].data(), "tinted once, and not by the other colour");
        assertArrayEquals(orange[1].data(), again[1].data());
    }

    private static int colour(MultimeshRenderer.Mesh[] made) {
        return (made[0].pass() == 1 ? made[0] : made[1]).data()[3];
    }

    @Test
    void aFluidWithoutAStillSpriteStillMakesItsFaces() {
        assertEquals(2, meshes(look(still)).length);
    }

    private static MultimeshRenderer.Mesh[] meshes(MultimeshFluid fluid) {
        return meshes(MultimeshCatalogTest.bake(model(), EmissivePolicy.PLAIN), fluid);
    }

    private static MultimeshRenderer.Mesh[] meshes(MultimeshCatalog catalog, MultimeshFluid fluid) {
        MultimeshTurn turn = MultimeshTurn.of(EnumFacing.NORTH, EnumFacing.NORTH, false);
        MultimeshAnimation animation =
                new MultimeshAnimation(catalog.model().at(1), turn, MultimeshCondition.State.IDLE);
        return MultimeshRenderer.meshes(
                catalog, animation, turn, MultimeshCatalog.Casing.of(side -> java.util.List.of()), Map.of(), tank -> {
                    assertEquals("in", tank);
                    return fluid;
                })[0];
    }

    /** A level with a face of a tank and a face of its own, and a point above it. */
    static MultimeshFile model() {
        String text = "{\"format\": \"orthrus:multimesh/1\", \"front\": \"north\", \"names\": {\"values\": [\"v\"],"
                + " \"places\": [], \"classes\": [], \"tanks\": [\"in\"], \"points\": [\"s\"]}, \"materials\": {\"f\":"
                + " {\"sprite\": \"@fluid\", \"role\": \"plain\", \"tank\": \"in\"}, \"m\": {\"sprite\":"
                + " \"gregtech:blocks/own\", \"role\": \"plain\"}}, \"pieces\": {\"p\": {\"cells\": {\"own\":"
                + " [[0,0,0]]}, \"body\": [], \"moving\": [{\"name\": \"a\", \"light\": [0,1,0], \"motion\":"
                + " {\"kind\": \"stretch\", \"pivot\": [0,0,0], \"axis\": [0,1,0], \"driver\": {\"kind\": \"value\","
                + " \"name\": \"v\"}}, \"groups\": [{\"faces\": {\"f\": [[[0,0,0,0,1024],[1024,0,0,1024,1024],"
                + "[1024,1024,0,1024,0],[0,1024,0,0,0]]], \"m\": [[[0,0,1024,0,0],[1024,0,1024,0,0],"
                + "[1024,1024,1024,0,0],[0,1024,1024,0,0]]]}}]}], \"points\": [{\"name\": \"s\", \"cell\": [0,1,0],"
                + " \"place\": [512,0,512], \"toward\": [0,1,0]}]}},"
                + " \"sizes\": [{\"count\": [1,1], \"pieces\": [\"p\"]}]}";
        return MultimeshReader.parse(text.getBytes(StandardCharsets.UTF_8));
    }
}
