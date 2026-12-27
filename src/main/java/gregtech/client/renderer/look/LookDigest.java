package gregtech.client.renderer.look;

import dev.orthlib.api.mesh.MeshMaterial;
import dev.orthlib.api.mesh.MeshPart;
import dev.orthlib.api.mesh.MeshQuad;
import dev.orthlib.api.mesh.MeshVertex;
import dev.orthlib.api.mesh.PartLayer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

/**
 * A SHA-256 digest of mesh parts: each part's layer, its materials and its quads, every coordinate by its exact bits.
 * Two descriptions have the same digest exactly when they would bake to the same quads.
 */
public final class LookDigest {

    private final MessageDigest digest;
    private int quads;

    public LookDigest() {
        try {
            this.digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("The JDK has no SHA-256", e);
        }
    }

    /** Adds parts, in order. */
    public LookDigest add(List<MeshPart> parts) {
        putInt(parts.size());
        for (MeshPart part : parts) {
            putString(
                    switch (part.layer()) {
                        case PartLayer.Game game -> "game:" + game.layer().name();
                        case PartLayer.Declared declared ->
                            "declared:" + declared.key().key();
                    });
            List<MeshMaterial> materials = part.mesh().materials();
            putInt(materials.size());
            for (MeshMaterial material : materials) {
                putString(material.spriteId());
                putInt(material.argb());
                putInt(material.tintIndex());
                putInt(material.diffuse() ? 1 : 0);
                putInt(material.lightFloor().block());
                putInt(material.lightFloor().sky());
            }
            putInt(part.mesh().quadCount());
            for (MeshQuad quad : part.mesh().quads()) {
                putInt(quad.material());
                putInt(quad.cullFace().map(Enum::ordinal).orElse(-1));
                for (MeshVertex vertex : quad.vertices()) {
                    putDouble(vertex.position().x());
                    putDouble(vertex.position().y());
                    putDouble(vertex.position().z());
                    putDouble(vertex.u());
                    putDouble(vertex.v());
                }
                quads++;
            }
        }
        return this;
    }

    /** How many quads have been added. */
    public int quads() {
        return quads;
    }

    /** The digest, as lowercase hexadecimal; the digest cannot be added to afterwards. */
    public String hex() {
        return HexFormat.of().formatHex(digest.digest());
    }

    private void putString(String value) {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        putInt(bytes.length);
        digest.update(bytes);
    }

    private void putDouble(double value) {
        long bits = Double.doubleToLongBits(value);
        putInt((int) (bits >>> 32));
        putInt((int) bits);
    }

    private void putInt(int value) {
        digest.update((byte) (value >>> 24));
        digest.update((byte) (value >>> 16));
        digest.update((byte) (value >>> 8));
        digest.update((byte) value);
    }
}
