package gregtech.client.renderer.look;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.NotNull;
import org.lwjgl.opengl.GL11;

/**
 * The {@code ITEM} buffers live item drawing writes into, one for each depth of drawing: a drawing that draws another
 * live item gets the next one, so neither writes into the other's. Each is kept and reused, and left ready for the next
 * drawing also after one that threw. Client thread.
 */
@SideOnly(Side.CLIENT)
final class LiveBuffers {

    private final List<BufferBuilder> buffers = new ArrayList<>();
    private int depth;

    /**
     * @param draw draws quads into the buffer it is given
     * @param read takes what was drawn out of the finished buffer
     */
    <T> T draw(@NotNull Consumer<BufferBuilder> draw, @NotNull Function<BufferBuilder, T> read) {
        if (depth == buffers.size()) buffers.add(new BufferBuilder(2048));
        BufferBuilder buffer = buffers.get(depth);
        buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.ITEM);
        depth++;
        boolean finished = false;
        try {
            draw.accept(buffer);
            buffer.finishDrawing();
            finished = true;
            return read.apply(buffer);
        } finally {
            depth--;
            if (!finished) buffer.finishDrawing();
        }
    }
}
