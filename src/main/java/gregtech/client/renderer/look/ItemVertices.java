package gregtech.client.renderer.look;

import java.io.BufferedOutputStream;
import java.io.Closeable;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.GZIPOutputStream;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.WorldVertexBufferUploader;
import net.minecraft.client.renderer.vertex.VertexFormat;
import net.minecraft.client.renderer.vertex.VertexFormatElement;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * The vertices a probe recorded, kept beside its report so that two runs can be compared value by value
 * ({@code tools/item_vertices.py}). The file is gzip: {@code GTIV}, a version, then for each drawing its name, whether
 * the order of its quads is not fixed, the elements of its vertex format (usage, type, index and count each), the size
 * of one vertex and its bytes, and at the end a zero byte. The elements are named so that drawings of two formats can
 * be compared by what their vertices mean.
 */
@SideOnly(Side.CLIENT)
final class ItemVertices implements Closeable {

    private final DataOutputStream out;

    ItemVertices(Path file) throws IOException {
        out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(file))));
        out.writeBytes("GTIV");
        out.writeInt(2);
    }

    void add(String name, VertexFormat format, byte[] vertices, boolean anyOrder) throws IOException {
        out.writeByte(1);
        out.writeUTF(name);
        out.writeBoolean(anyOrder);
        out.writeByte(format.getElementCount());
        for (VertexFormatElement element : format.getElements()) {
            out.writeUTF(element.getUsage().name());
            out.writeUTF(element.getType().name());
            out.writeByte(element.getIndex());
            out.writeByte(element.getElementCount());
        }
        out.writeInt(format.getSize());
        out.writeInt(vertices.length);
        out.write(vertices);
    }

    @Override
    public void close() throws IOException {
        out.writeByte(0);
        out.close();
    }

    /** One buffer a drawing handed to the game's tessellator. */
    record Drawn(VertexFormat format, byte[] vertices) {}

    /** Runs a drawing, keeping every buffer it hands to the game's tessellator. The buffers are drawn as ever. */
    static List<Drawn> captured(Runnable drawing) {
        Capture capture = new Capture();
        Object held = ItemPoseProbe.swap(capture);
        try {
            drawing.run();
        } finally {
            ItemPoseProbe.swap(held);
        }
        return capture.drawn;
    }

    private static final class Capture extends WorldVertexBufferUploader {

        private final List<Drawn> drawn = new ArrayList<>();

        @Override
        public void draw(BufferBuilder buffer) {
            drawn.add(new Drawn(buffer.getVertexFormat(), bytes(buffer)));
            super.draw(buffer);
        }
    }

    /**
     * A copy of the finished buffer's vertices with their padding cleared. Nothing writes the padding, so the game's
     * tessellator, whose buffer is used again and again, still holds what an earlier drawing left there.
     */
    static byte[] bytes(BufferBuilder buffer) {
        VertexFormat format = buffer.getVertexFormat();
        byte[] drawn = new byte[buffer.getVertexCount() * format.getSize()];
        ByteBuffer bytes = buffer.getByteBuffer().duplicate();
        bytes.position(0);
        bytes.get(drawn);
        for (int i = 0; i < format.getElementCount(); i++) {
            VertexFormatElement element = format.getElement(i);
            if (element.getUsage() != VertexFormatElement.EnumUsage.PADDING) continue;
            for (int at = format.getOffset(i); at < drawn.length; at += format.getSize()) {
                Arrays.fill(drawn, at, at + element.getSize(), (byte) 0);
            }
        }
        return drawn;
    }

    /** The vertices with their quads sorted, for a drawing whose order is not fixed. */
    static byte[] sorted(byte[] drawn, VertexFormat format) {
        int quad = 4 * format.getSize();
        List<byte[]> quads = new ArrayList<>();
        for (int at = 0; at < drawn.length; at += quad) {
            quads.add(Arrays.copyOfRange(drawn, at, at + quad));
        }
        quads.sort(Arrays::compare);
        ByteBuffer sorted = ByteBuffer.allocate(drawn.length);
        quads.forEach(sorted::put);
        return sorted.array();
    }
}
