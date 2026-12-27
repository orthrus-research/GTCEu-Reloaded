package gregtech.client.renderer;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A buffer to capture quads from ({@link CapturedQuads}) that also remembers which sprite a quad shows, where its
 * drawing says so. Vertices alone do not tell, and a renderer finds a connected texture by the quad's sprite.
 */
@SideOnly(Side.CLIENT)
public final class CaptureBuffer extends BufferBuilder {

    private final Int2ObjectMap<TextureAtlasSprite> sprites = new Int2ObjectOpenHashMap<>();

    public CaptureBuffer(int size) {
        super(size);
    }

    /** Says which sprite the quad drawn next shows, if quads are being captured. */
    public static void nameNext(@Nullable BufferBuilder buffer, @NotNull TextureAtlasSprite sprite) {
        if (buffer instanceof CaptureBuffer capture) capture.sprites.put(capture.getVertexCount() / 4, sprite);
    }

    /** The sprite named for a quad, by its place in the order drawn, or {@code null}. */
    static @Nullable TextureAtlasSprite named(@NotNull BufferBuilder buffer, int quad) {
        return buffer instanceof CaptureBuffer capture ? capture.sprites.get(quad) : null;
    }

    /** Adds every quad of a finished buffer, with the sprites named for them. */
    public static void append(@NotNull BufferBuilder to, @NotNull BufferBuilder from) {
        int[] data = new int[from.getVertexCount() * from.getVertexFormat().getIntegerSize()];
        from.getByteBuffer().asIntBuffer().get(data);
        if (to instanceof CaptureBuffer target && from instanceof CaptureBuffer source) {
            int first = target.getVertexCount() / 4;
            for (var named : source.sprites.int2ObjectEntrySet()) {
                target.sprites.put(first + named.getIntKey(), named.getValue());
            }
        }
        to.addVertexData(data);
    }

    @Override
    public void reset() {
        super.reset();
        sprites.clear();
    }
}
