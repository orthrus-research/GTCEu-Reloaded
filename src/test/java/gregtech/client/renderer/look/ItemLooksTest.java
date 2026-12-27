package gregtech.client.renderer.look;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gregtech.Bootstrap;
import gregtech.api.look.MachineLook;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** How a machine's item is answered: baked or live, what is kept, and what a failing or nested drawing leaves. */
class ItemLooksTest {

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
    }

    @Test
    void onlyADescribedMachineThatDrawsNothingEveryFrameIsBaked() {
        MachineLook described = new MachineLook.Builder().build(null, false, 0x3F, 0);
        MachineLook captured = new MachineLook.Builder().captureBody().build(null, false, 0x3F, 0);
        assertTrue(MachineItemModel.isBaked(described));
        assertFalse(MachineItemModel.isBaked(captured));
        assertFalse(MachineItemModel.isBaked(null), "one that draws every frame");
    }

    @Test
    void theLeastRecentlyUsedModelGoesAtTheBound() {
        ItemLooks<Integer, String> looks = new ItemLooks<>();
        for (int i = 0; i < 1024; i++) looks.put(i, "model");
        assertEquals("model", looks.get(0));
        looks.put(1024, "model");
        assertEquals(1024, looks.size());
        assertNull(looks.get(1), "the one used longest ago");
        assertEquals("model", looks.get(0), "one used since");
    }

    @Test
    void everyBakeOfTheLooksStartsWithNoItemModels() {
        LookCatalog.Baked first = bake();
        LookCatalog.Baked second = bake();
        try {
            assertNotSame(first.items(), second.items());
            assertEquals(0, second.items().size());
        } finally {
            first.catalog().close();
            second.catalog().close();
        }
    }

    static final class Sprite extends TextureAtlasSprite {

        Sprite(String name) {
            super(name);
            setIconWidth(16);
            setIconHeight(16);
            initSprite(256, 256, 16, 32, false);
        }
    }

    static LookCatalog.Baked bake() {
        return LookCatalog.build(
                EmissivePolicy.PLAIN, CubeLookDigestTest::hasTexture, Sprite::new, new Object(), Map.of(), () -> {});
    }

    @Test
    void aFailingDrawingIsContainedLoggedOnceAndTriedAgain() {
        List<Object> logged = new ArrayList<>();
        ItemLooks.Failures failures = new ItemLooks.Failures((id, failure) -> logged.add(id));
        for (int draw = 0; draw < 100; draw++) {
            assertEquals("missing", failures.contain("a", () -> fail(new IllegalStateException()), () -> "missing"));
            assertEquals("missing", failures.contain("b", () -> fail(new NoClassDefFoundError()), () -> "missing"));
        }
        assertEquals(List.of("a", "b"), logged);
        assertEquals("model", failures.contain("a", () -> "model", () -> "missing"), "a passing fault heals");
        failures.clear();
        failures.contain("a", () -> fail(new IllegalStateException()), () -> "missing");
        assertEquals(List.of("a", "b", "a"), logged);
        assertThrows(
                AssertionError.class, () -> failures.contain("c", () -> fail(new AssertionError()), () -> "missing"));
    }

    private static String fail(Throwable failure) {
        if (failure instanceof Error error) throw error;
        throw (RuntimeException) failure;
    }

    @Test
    void aDrawingWithinADrawingWritesIntoItsOwnBuffer() {
        LiveBuffers buffers = new LiveBuffers();
        List<BufferBuilder> used = new ArrayList<>();
        int[] inner = new int[1];
        int outer = buffers.draw(
                buffer -> {
                    used.add(buffer);
                    vertices(buffer, 4);
                    inner[0] = buffers.draw(
                            nested -> {
                                used.add(nested);
                                vertices(nested, 8);
                            },
                            BufferBuilder::getVertexCount);
                    vertices(buffer, 4);
                },
                BufferBuilder::getVertexCount);
        assertEquals(8, outer);
        assertEquals(8, inner[0]);
        assertNotSame(used.get(0), used.get(1));
        buffers.draw(used::add, BufferBuilder::getVertexCount);
        assertTrue(used.get(2) == used.get(0), "the buffer is reused");
    }

    @Test
    void aDrawingThatThrowsLeavesTheBufferReady() {
        LiveBuffers buffers = new LiveBuffers();
        assertThrows(
                IllegalStateException.class,
                () -> buffers.draw(
                        buffer -> {
                            vertices(buffer, 3);
                            throw new IllegalStateException();
                        },
                        BufferBuilder::getVertexCount));
        assertEquals(4, buffers.draw(buffer -> vertices(buffer, 4), BufferBuilder::getVertexCount));
    }

    private static void vertices(BufferBuilder buffer, int count) {
        for (int i = 0; i < count; i++) {
            buffer.pos(i, 0, 0)
                    .color(255, 255, 255, 255)
                    .tex(0, 0)
                    .normal(0, 1, 0)
                    .endVertex();
        }
    }
}
