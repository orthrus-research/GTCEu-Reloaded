package gregtech.client.renderer.look;

import dev.orthlib.api.mesh.MeshPart;
import dev.orthlib.api.mesh.PartLayer;
import dev.orthlib.api.mesh.PartSelection;
import gregtech.api.util.GTLog;
import gregtech.client.renderer.CapturedQuads;
import gregtech.client.renderer.ICubeRenderer;
import gregtech.client.renderer.handler.MetaTileEntityRenderer;
import gregtech.client.renderer.texture.Textures;
import gregtech.common.ConfigHolder;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.renderer.vertex.VertexFormat;
import net.minecraft.util.BlockRenderLayer;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * The look parity check, a probe for the game tests (on with {@code -Dgregtech.lookParity=true}): for every cube
 * renderer, in every {@link LookState} and game layer, the quads the renderer draws through CodeChickenLib against the
 * quads of its baked look, on the game's block atlas. Quads are compared by layer, corner positions, atlas UVs, colour
 * and whether they are lit fully, as a multiset; the corner a quad starts at does not matter, its winding does. It runs
 * once for emissive textures falling back to {@code CUTOUT} and once with them off, and writes {@code look-parity.txt}
 * in the game folder and a line for each run to the log.
 */
@SideOnly(Side.CLIENT)
public final class LookParity {

    public static final boolean ON = Boolean.getBoolean("gregtech.lookParity");
    private static final int SHOWN = 8;

    private LookParity() {}

    /** Runs the check after the looks are baked. Client thread. */
    public static void run() {
        Path report = Minecraft.getMinecraft().gameDir.toPath().resolve("look-parity.txt");
        boolean emissive = ConfigHolder.client.machinesEmissiveTextures;
        try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(report, StandardCharsets.UTF_8))) {
            for (EmissivePolicy policy : List.of(EmissivePolicy.FALLBACK, EmissivePolicy.PLAIN)) {
                ConfigHolder.client.machinesEmissiveTextures = policy != EmissivePolicy.PLAIN;
                check(policy, out);
            }
        } catch (IOException | RuntimeException e) {
            GTLog.logger.error("look parity: could not run", e);
        } finally {
            ConfigHolder.client.machinesEmissiveTextures = emissive;
        }
    }

    private static void check(EmissivePolicy policy, PrintWriter out) {
        TextureMap atlas = Minecraft.getMinecraft().getTextureMapBlocks();
        TextureAtlasSprite missing = atlas.getMissingSprite();
        LookCatalog.Baked baked = LookCatalog.build(
                policy, LookCatalog::hasTexture, atlas::getAtlasSprite, atlas, Map.of(), LookCatalog::checkThread);
        int renderers = 0, states = 0, same = 0, differ = 0;
        try {
            for (Map.Entry<String, ICubeRenderer> entry : new TreeMap<>(Textures.CUBE_RENDERER_REGISTRY).entrySet()) {
                PartSelection[] byState = baked.selections().get(entry.getValue());
                if (byState == null) {
                    out.println(policy + " " + entry.getKey() + ": no look");
                    continue;
                }
                renderers++;
                int shown = 0;
                for (LookState state : LookState.ALL) {
                    states++;
                    List<String> drawn = new ArrayList<>();
                    for (BlockRenderLayer layer : BlockRenderLayer.values()) {
                        for (BakedQuad quad : CapturedQuads.of(
                                MetaTileEntityRenderer.drawCube(
                                        entry.getValue(), layer, state.front(), state.active(), state.workingEnabled()),
                                missing)) {
                            drawn.add(key(layer.name(), quad));
                        }
                    }
                    List<String> looked = new ArrayList<>();
                    PartSelection selection = byState[state.index()];
                    for (int i = 0; i < selection.size(); i++) {
                        int number = selection.part(i);
                        String layer = layerName(baked.parts().get(number));
                        for (BakedQuad quad : baked.catalog().quads(number)) {
                            looked.add(key(layer, quad));
                        }
                    }
                    Collections.sort(drawn);
                    Collections.sort(looked);
                    if (drawn.equals(looked)) {
                        same++;
                        continue;
                    }
                    differ++;
                    if (shown++ < SHOWN) {
                        out.println(policy + " " + entry.getKey() + " " + state + ": differs");
                        List<String> onlyDrawn = new ArrayList<>(drawn);
                        looked.forEach(onlyDrawn::remove);
                        List<String> onlyLooked = new ArrayList<>(looked);
                        drawn.forEach(onlyLooked::remove);
                        onlyDrawn.forEach(quad -> out.println("  drawn only:  " + quad));
                        onlyLooked.forEach(quad -> out.println("  look only:   " + quad));
                    }
                }
            }
        } finally {
            baked.catalog().close();
        }
        String line = "look parity: policy=" + policy + " renderers=" + renderers + " states=" + states + " same="
                + same + " differ=" + differ;
        out.println(line);
        GTLog.logger.info(line);
    }

    private static String layerName(MeshPart part) {
        PartLayer layer = part.layer();
        if (layer instanceof PartLayer.Game game) return game.layer().name();
        return ((PartLayer.Declared) layer).key().toString();
    }

    /** A quad as compared: layer, full light, colour, then its corners from the least one, in winding order. */
    static String key(String layer, BakedQuad quad) {
        return key(layer, quad, null);
    }

    /**
     * @param tints the colours of the tint slots as {@code 0xRRGGBB}, applied to a tinted quad as the game applies
     *              them, or {@code null} to leave the quad's colour as it is
     */
    static String key(String layer, BakedQuad quad, int @org.jetbrains.annotations.Nullable [] tints) {
        VertexFormat format = quad.getFormat();
        int stride = format.getIntegerSize();
        int uv = format.getUvOffsetById(0) / 4;
        int[] data = quad.getVertexData();
        boolean lit = false;
        if (format.hasUvOffset(1)) {
            int light = data[format.getUvOffsetById(1) / 4];
            lit = (light & 0xFFFF) >= 0xF0 && (light >>> 16) >= 0xF0;
        }
        int colour = format.hasColor() ? data[format.getColorOffset() / 4] : -1;
        if (tints != null && quad.hasTintIndex()) {
            int rgb = tints[quad.getTintIndex()];
            // The vertex colour's bytes are red, green, blue and alpha, low byte first.
            colour = colour & 0xFF000000
                    | ((colour >> 16 & 0xFF) * (rgb & 0xFF) / 255) << 16
                    | ((colour >> 8 & 0xFF) * (rgb >> 8 & 0xFF) / 255) << 8
                    | (colour & 0xFF) * (rgb >> 16 & 0xFF) / 255;
        }
        String[] corners = new String[4];
        for (int v = 0; v < 4; v++) {
            int at = v * stride;
            corners[v] = String.format(
                    "(%d %d %d | %d %d)",
                    Math.round(Float.intBitsToFloat(data[at]) * 10_000),
                    Math.round(Float.intBitsToFloat(data[at + 1]) * 10_000),
                    Math.round(Float.intBitsToFloat(data[at + 2]) * 10_000),
                    Math.round(Float.intBitsToFloat(data[at + uv]) * 100_000),
                    Math.round(Float.intBitsToFloat(data[at + uv + 1]) * 100_000));
        }
        int first = 0;
        for (int v = 1; v < 4; v++) {
            if (corners[v].compareTo(corners[first]) < 0) first = v;
        }
        StringBuilder key = new StringBuilder(layer).append(lit ? " lit" : "").append(String.format(" #%08x", colour));
        for (int v = 0; v < 4; v++) {
            key.append(' ').append(corners[(first + v) % 4]);
        }
        return key.toString();
    }
}
