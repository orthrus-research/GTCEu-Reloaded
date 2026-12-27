package gregtech.client.renderer.look;

import dev.orthlib.api.geometry.BoxFace;
import dev.orthlib.api.mesh.MeshPart;
import dev.orthlib.api.mesh.MeshQuad;
import dev.orthlib.api.mesh.PartSelection;
import dev.orthlib.api.render.DeclaredLayer;
import dev.orthlib.api.render.RenderKey;
import dev.orthlib.client.mesh.PartCatalog;
import gregtech.api.look.LookKey;
import gregtech.api.look.LookTurn;
import gregtech.api.unification.material.info.MaterialIconSet;
import gregtech.api.unification.material.info.MaterialIconType;
import gregtech.api.util.GTLog;
import gregtech.api.util.ResourceHelper;
import gregtech.client.renderer.EmissiveLayer;
import gregtech.client.renderer.ICubeRenderer;
import gregtech.client.renderer.texture.Textures;
import gregtech.common.ConfigHolder;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.util.EnumFacing;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.Nullable;

/**
 * The cube renderers' looks baked for the current block atlas (step G4's bake): every part of every look in every
 * {@link LookState} added once to one OrthLib {@link PartCatalog}, equal parts shared, and for each renderer and state
 * the selection of its parts, and the parts of every pipe look and frame. It is baked again with the models and when the emissive settings change; the catalog
 * it replaces is closed. The machine block's model ({@link MachineModel}) draws machines from it.
 */
@SideOnly(Side.CLIENT)
public final class LookCatalog {

    @Nullable
    private static volatile Baked current;

    private LookCatalog() {}

    /** Bakes the looks for the block atlas as it is now. Client thread, with the atlas stitched. */
    public static void bake() {
        Baked baked;
        try {
            EmissivePolicy policy = policy();
            TextureMap atlas = Minecraft.getMinecraft().getTextureMapBlocks();
            Map<RenderKey, DeclaredLayer<IBlockState>> layers = new HashMap<>();
            DeclaredLayer<IBlockState> bloom = EmissiveLayer.declaredLayer();
            // pipes draw their emissive faces in the declared layer whenever it is declared, as they did by hand
            if (bloom != null) {
                layers.put(LookSink.BLOOM, bloom);
            }
            baked = build(
                    policy, LookCatalog::hasTexture, atlas::getAtlasSprite, atlas, layers, LookCatalog::checkThread);
        } catch (RuntimeException e) {
            // Machines draw from the looks: without them they would draw nothing, so a failed bake stops the game.
            throw new IllegalStateException("Could not bake the cube renderers' looks", e);
        }
        publish(baked);
        GTLog.logger.info(
                "Baked {} look parts of {} quads for {} cube renderers",
                baked.catalog.partCount(),
                baked.catalog.quadCount(),
                baked.selections.size());
    }

    /** Draws from {@code baked} from now on, or from nothing for {@code null}, and closes the looks it replaces. */
    static void publish(@Nullable Baked baked) {
        Baked old = current;
        current = baked;
        if (old != null) {
            old.catalog.close();
        }
    }

    /** Bakes the looks again if they have been baked: the emissive layer or its settings changed. Client thread. */
    public static void refresh() {
        if (current != null) {
            bake();
        }
    }

    /** @return the catalog baked last, or {@code null} before the first bake */
    @Nullable
    public static PartCatalog catalog() {
        Baked baked = current;
        return baked == null ? null : baked.catalog;
    }

    /** @return the looks baked last, or {@code null} before the first bake */
    @Nullable
    static Baked baked() {
        return current;
    }

    /** @return the parts a renderer draws in a state, or {@code null} for a renderer with no baked look */
    @Nullable
    public static PartSelection selection(ICubeRenderer renderer, LookState state) {
        Baked baked = current;
        if (baked == null) return null;
        PartSelection[] byState = baked.selections.get(renderer);
        return byState == null ? null : byState[state.index()];
    }

    /** Where emissive faces go under the settings and the layer declared now. */
    static EmissivePolicy policy() {
        if (!ConfigHolder.client.machinesEmissiveTextures) return EmissivePolicy.PLAIN;
        return EmissiveLayer.declaredLayer() == null ? EmissivePolicy.FALLBACK : EmissivePolicy.DECLARED;
    }

    /**
     * Describes every registered renderer's look in every state and bakes the parts.
     *
     * @param sprites the atlas's sprite for a sprite id
     * @param layers  the declared layers the parts name
     */
    static Baked build(
            EmissivePolicy policy,
            TextureProbe probe,
            Function<String, TextureAtlasSprite> sprites,
            Object atlas,
            Map<RenderKey, ? extends DeclaredLayer<?>> layers,
            Runnable threadCheck) {
        List<MeshPart> parts = new ArrayList<>();
        Map<String, Integer> numbers = new HashMap<>();
        Map<ICubeRenderer, PartSelection[]> selections = new IdentityHashMap<>();
        for (ICubeRenderer renderer : new TreeMap<>(Textures.CUBE_RENDERER_REGISTRY).values()) {
            CubeLook look = renderer.look(probe);
            if (look == null) continue;
            selections.put(renderer, select(look, policy, parts, numbers));
        }
        Map<String, PartSelection[]> shapes = new HashMap<>();
        ShapeLooks.all().forEach((key, look) -> shapes.put(key, select(look, policy, parts, numbers)));
        boolean emissiveDeclared = layers.containsKey(LookSink.BLOOM);
        Map<String, Int2ObjectMap<int[]>> pipes = new HashMap<>();
        PipeLooks.all().forEach((key, look) -> {
            Int2ObjectOpenHashMap<int[]> byCode = new Int2ObjectOpenHashMap<>();
            PipeParts.parts(look, emissiveDeclared)
                    .forEach((code, codeParts) -> byCode.put((int) code, number(codeParts, parts, numbers)));
            byCode.trim();
            pipes.put(key, byCode);
        });
        Map<String, int[][]> frames = new HashMap<>();
        for (MaterialIconSet set : MaterialIconSet.ICON_SETS.values()) {
            String sprite = MaterialIconType.frameGt.getBlockTexturePath(set).toString();
            frames.computeIfAbsent(sprite, key -> {
                List<List<MeshPart>> faces = PipeParts.frame(key);
                int[][] bySide = new int[faces.size()][];
                for (int side = 0; side < bySide.length; side++) {
                    bySide[side] = number(faces.get(side), parts, numbers);
                }
                return bySide;
            });
        }

        Map<String, TextureAtlasSprite> bySprite = new HashMap<>();
        for (MeshPart part : parts) {
            part.mesh().materials().forEach(material -> bySprite.computeIfAbsent(material.spriteId(), sprites));
        }
        PartCatalog catalog = PartCatalog.bake(parts, atlas, bySprite, layers, threadCheck);
        List<EnumFacing[]> culls = new ArrayList<>(parts.size());
        for (MeshPart part : parts) {
            List<MeshQuad> quads = part.mesh().quads();
            EnumFacing[] sides = new EnumFacing[quads.size()];
            for (int i = 0; i < sides.length; i++) {
                sides[i] = quads.get(i).cullFace().map(LookCatalog::facing).orElse(null);
            }
            culls.add(sides);
        }
        return new Baked(
                catalog,
                selections,
                Map.copyOf(shapes),
                Map.copyOf(pipes),
                Map.copyOf(frames),
                List.copyOf(parts),
                List.copyOf(culls),
                new ConcurrentHashMap<>(),
                new ItemLooks<>());
    }

    /** Describes a look in every state, adding the parts not yet among {@code parts}, and selects each state's. */
    private static PartSelection[] select(
            CubeLook look, EmissivePolicy policy, List<MeshPart> parts, Map<String, Integer> numbers) {
        PartSelection[] byState = new PartSelection[LookState.ALL.size()];
        for (LookState state : LookState.ALL) {
            LookSink sink = new LookSink(policy);
            look.describe(state, sink);
            int[] selected = number(sink.parts(), parts, numbers);
            byState[state.index()] = selected.length == 0 ? PartSelection.none() : PartSelection.of(selected);
        }
        return byState;
    }

    /** Numbers parts, adding those not yet among {@code parts}: equal parts share a number. */
    private static int[] number(List<MeshPart> described, List<MeshPart> parts, Map<String, Integer> numbers) {
        int[] numbered = new int[described.size()];
        for (int i = 0; i < numbered.length; i++) {
            MeshPart part = described.get(i);
            numbered[i] =
                    numbers.computeIfAbsent(new LookDigest().add(List.of(part)).hex(), digest -> {
                        parts.add(part);
                        return parts.size() - 1;
                    });
        }
        return numbered;
    }

    private static EnumFacing facing(BoxFace face) {
        return switch (face) {
            case MIN_Y -> EnumFacing.DOWN;
            case MAX_Y -> EnumFacing.UP;
            case MIN_Z -> EnumFacing.NORTH;
            case MAX_Z -> EnumFacing.SOUTH;
            case MIN_X -> EnumFacing.WEST;
            case MAX_X -> EnumFacing.EAST;
        };
    }

    static boolean hasTexture(String spriteId) {
        int colon = spriteId.indexOf(':');
        return ResourceHelper.doResourcepacksHaveTexture(
                spriteId.substring(0, colon), spriteId.substring(colon + 1), true);
    }

    static void checkThread() {
        if (!Minecraft.getMinecraft().isCallingFromMinecraftThread()) {
            throw new IllegalStateException("The looks are baked on the client thread");
        }
    }

    /**
     * @param shapes      the parts each shape look draws in each state, by the shape's key
     * @param pipes       the parts each pipe look draws for each of its face codes ({@link PipeFaces}), by the look's
     *                    key
     * @param frames      the parts a frame draws on each side, by side index, by the frame's sprite
     * @param parts       the catalog's parts by number, as described
     * @param culls       for each part, the side each of its quads is culled by, in order, or {@code null} for none
     * @param transformed each part's quads tinted, lifted and turned as machines have asked, made once each
     * @param items       the item models made from these looks and drawings of this atlas
     */
    record Baked(
            PartCatalog catalog,
            Map<ICubeRenderer, PartSelection[]> selections,
            Map<String, PartSelection[]> shapes,
            Map<String, Int2ObjectMap<int[]>> pipes,
            Map<String, int[][]> frames,
            List<MeshPart> parts,
            List<EnumFacing[]> culls,
            ConcurrentHashMap<LookQuads.Key, List<BakedQuad>> transformed,
            ItemLooks<Object, IBakedModel> items) {

        /** @return a part's quads with a machine entry's tint, lift and turn, made once and kept with these looks */
        List<BakedQuad> quads(int part, int tint, @Nullable EnumFacing lift, int steps, LookTurn turn) {
            if (tint < 0 && lift == null && turn.isNone()) return catalog.quads(part);
            return transformed.computeIfAbsent(
                    new LookQuads.Key(part, tint, lift, steps, turn),
                    key -> LookQuads.transform(catalog.quads(part), tint, lift, steps, turn));
        }

        /**
         * @return the parts a look key draws in a state: a cube renderer's or a shape's, or {@code null} for a key with
         *         no baked look
         */
        @Nullable
        PartSelection selection(LookKey key, LookState state) {
            PartSelection[] byState = shapes.get(key.key());
            if (byState == null) {
                ICubeRenderer renderer = LookKeys.find(key);
                byState = renderer == null ? null : selections.get(renderer);
            }
            return byState == null ? null : byState[state.index()];
        }

        /** @return the side a part's quad is culled by once turned, or {@code null} for a quad never culled */
        @Nullable
        EnumFacing cull(int part, int quad, LookTurn turn) {
            EnumFacing side = culls.get(part)[quad];
            return side == null || turn.isNone() ? side : turn.turn(side);
        }
    }
}
