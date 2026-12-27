package gregtech.client.renderer.pipe;

import static org.junit.jupiter.api.Assertions.assertEquals;

import codechicken.lib.render.CCRenderState;
import gregtech.Bootstrap;
import gregtech.api.cover.Cover;
import gregtech.api.cover.CoverDefinition;
import gregtech.api.cover.CoverHolder;
import gregtech.client.renderer.cclop.LightMapOperation;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.Map;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.item.ItemStack;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.lwjgl.opengl.GL11;

/** A cover on a pipe that throws while drawing is left out, and takes nothing else with it. */
class PipeCoversTest {

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
    }

    @Test
    void aThrowingCoverIsLeftOutWholeAndTheOthersAreDrawnOnce() {
        Map<EnumFacing, Cover> covers = Map.of(
                EnumFacing.DOWN,
                cover("good", false),
                EnumFacing.UP,
                cover("broken", true),
                EnumFacing.NORTH,
                cover("other", false));
        CoverHolder holder = proxy(CoverHolder.class, (self, method, args) -> switch (method.getName()) {
            case "getCoverAtSide" -> covers.get((EnumFacing) args[0]);
            case "getPaintingColorForRendering" -> -1;
            case "getCoverPlateThickness" -> 0.0;
            case "shouldRenderCoverBackSides" -> false;
            default -> InvocationHandler.invokeDefault(self, method, args);
        });
        BufferBuilder buffer = new BufferBuilder(256);
        buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.BLOCK);
        CCRenderState renderState = CCRenderState.instance();
        renderState.reset();
        renderState.bind(buffer);
        // the pipe's own quad, drawn before the covers
        quad(buffer);
        for (int pass = 0; pass < 3; pass++) {
            PipeRenderer.drawCovers(holder, renderState, buffer, BlockRenderLayer.CUTOUT, new LightMapOperation(0, 0));
        }
        buffer.finishDrawing();
        // the pipe's, then the two good covers in each pass; nothing of the broken one
        assertEquals(4 * (1 + 2 * 3), buffer.getVertexCount());
    }

    /** A cover that draws a quad, and then throws if broken. */
    private static Cover cover(String name, boolean broken) {
        CoverDefinition definition =
                new CoverDefinition(new ResourceLocation("gtaddon", name), (d, view, side) -> null, ItemStack.EMPTY);
        return proxy(Cover.class, (self, method, args) -> switch (method.getName()) {
            case "getDefinition" -> definition;
            case "canRenderInLayer" -> true;
            case "canRenderBackside" -> false;
            case "renderCover" -> {
                quad(((CCRenderState) args[0]).r);
                if (broken) throw new IllegalStateException();
                yield null;
            }
            default -> null;
        });
    }

    private static void quad(BufferBuilder buffer) {
        for (int v = 0; v < 4; v++) {
            buffer.pos(v & 1, v >> 1, 0)
                    .color(255, 255, 255, 255)
                    .tex(0, 0)
                    .lightmap(0, 0)
                    .endVertex();
        }
    }

    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, handler));
    }
}
