package gregtech.client.renderer.look;

import dev.orthlib.api.render.DeclaredLayer;
import dev.orthlib.api.render.RenderKey;
import gregtech.api.util.GTLog;
import gregtech.client.renderer.EmissiveLayer;
import gregtech.common.ConfigHolder;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.Nullable;

/**
 * The models of machines built from many blocks: which there are, read from
 * {@code assets/<modid>/multimeshes/<name>.json} when the block atlas is stitched, so that a resource pack can replace
 * one, and baked with the other models. A file that is missing or bad, or that names a texture that is missing or cannot
 * be stitched, is logged and left out: its machine is drawn as plain cubes. With three-dimensional machines turned off
 * none is read.
 */
@SideOnly(Side.CLIENT)
public final class Multimeshes {

    private static final Set<ResourceLocation> declared = new LinkedHashSet<>();

    private static volatile Map<ResourceLocation, MultimeshFile> usable = Map.of();

    private static volatile Map<ResourceLocation, MultimeshCatalog> baked = Map.of();

    /** Whether a bake has run, whatever it made. */
    private static boolean hasBaked;

    private Multimeshes() {}

    /**
     * Names a model to read at every stitch of the block atlas from now on. Client thread, before the atlas is stitched.
     *
     * @param model {@code modid:name}, for the file {@code assets/modid/multimeshes/name.json}
     */
    public static void declare(ResourceLocation model) {
        declared.add(model);
    }

    /** Reads every declared model again, replacing those read before. */
    public static void load(Meshes.Source source) {
        Map<ResourceLocation, MultimeshFile> read = new LinkedHashMap<>();
        if (ConfigHolder.client.enableThreeDimensionalMachines) {
            for (ResourceLocation model : declared) {
                ResourceLocation file = file(model);
                MultimeshFile parsed = read(source, file);
                if (parsed == null) continue;
                try {
                    textures(parsed).forEach(sprite -> Meshes.checkTexture(source, new ResourceLocation(sprite)));
                    read.put(model, parsed);
                } catch (IllegalArgumentException e) {
                    refuse(file, e.getMessage());
                } catch (RuntimeException | StackOverflowError | OutOfMemoryError e) {
                    // a resource pack may fail in its own way: that costs this model, not the others
                    refuse(file, e.toString());
                }
            }
        }
        usable = Map.copyOf(read);
    }

    /**
     * Leaves out the models with a sprite the atlas could not take.
     *
     * @param stitched whether the atlas holds a sprite
     */
    public static void keepStitched(Predicate<String> stitched) {
        Map<ResourceLocation, MultimeshFile> kept = new LinkedHashMap<>(usable);
        usable.forEach((model, parsed) -> textures(parsed)
                .filter(stitched.negate())
                .findFirst()
                .ifPresent(sprite -> {
                    refuse(file(model), "the texture " + sprite + " could not be loaded");
                    kept.remove(model);
                }));
        usable = Map.copyOf(kept);
    }

    /** @return every sprite the models draw, for the atlas */
    public static Set<String> sprites() {
        Set<String> sprites = new LinkedHashSet<>();
        usable.values().forEach(parsed -> textures(parsed).forEach(sprites::add));
        return sprites;
    }

    /** Bakes the models read last for the block atlas as it is now. Client thread, with the atlas stitched. */
    public static void bake() {
        hasBaked = true;
        if (usable.isEmpty()) {
            baked = Map.of();
            MultimeshCells.rebaked();
            return;
        }
        TextureMap atlas = Minecraft.getMinecraft().getTextureMapBlocks();
        Map<RenderKey, DeclaredLayer<IBlockState>> layers = new HashMap<>();
        DeclaredLayer<IBlockState> bloom = EmissiveLayer.declaredLayer();
        if (bloom != null) layers.put(LookSink.BLOOM, bloom);
        bake(
                LookCatalog.policy(),
                atlas::getAtlasSprite,
                atlas.getMissingSprite(),
                atlas,
                layers,
                LookCatalog::checkThread);
    }

    /** Bakes the models again if a bake has run: the emissive layer or its settings changed. Client thread. */
    public static void refresh() {
        refresh(Multimeshes::bake);
    }

    static void refresh(Runnable bake) {
        if (hasBaked) bake.run();
    }

    /** Bakes the models read last and replaces the catalogs baked before with theirs, all at once. */
    static void bake(
            EmissivePolicy policy,
            Function<String, TextureAtlasSprite> sprites,
            TextureAtlasSprite standIn,
            Object atlas,
            Map<RenderKey, ? extends DeclaredLayer<?>> layers,
            Runnable threadCheck) {
        hasBaked = true;
        Map<ResourceLocation, MultimeshCatalog> catalogs = new LinkedHashMap<>();
        usable.forEach((model, parsed) -> {
            try {
                catalogs.put(
                        model, MultimeshCatalog.bake(parsed, policy, sprites, standIn, atlas, layers, threadCheck));
            } catch (RuntimeException | StackOverflowError | OutOfMemoryError e) {
                refuse(file(model), e.toString());
            }
        });
        baked = Map.copyOf(catalogs);
        MultimeshCells.rebaked();
    }

    /**
     * @return the quads of a model as baked last, or {@code null} where it is not declared, left out or not yet baked.
     *         Any thread may ask; what it returns stays good after the next bake, which makes another.
     */
    static @Nullable MultimeshCatalog catalog(ResourceLocation model) {
        return baked.get(model);
    }

    /** @return every model baked last, by its id */
    static Map<ResourceLocation, MultimeshCatalog> catalogs() {
        return baked;
    }

    /** @return the model of a file, or {@code null} with the reason logged */
    static @Nullable MultimeshFile read(Meshes.Source source, ResourceLocation file) {
        try (InputStream stream = source.open(file)) {
            // one byte more than a file may have tells that it is too long, without holding the rest
            return MultimeshReader.parse(stream.readNBytes(MultimeshJson.MAX_BYTES + 1));
        } catch (FileNotFoundException e) {
            refuse(file, "there is no such file");
        } catch (IOException | RuntimeException | StackOverflowError | OutOfMemoryError e) {
            refuse(file, e.toString());
        }
        return null;
    }

    private static Stream<String> textures(MultimeshFile model) {
        List<MultimeshMaterial> materials = List.copyOf(model.materials().values());
        return materials.stream()
                .filter(material -> !material.casing() && !material.fluid())
                .map(MultimeshMaterial::sprite);
    }

    private static ResourceLocation file(ResourceLocation model) {
        return new ResourceLocation(model.getNamespace(), "multimeshes/" + model.getPath() + ".json");
    }

    private static void refuse(ResourceLocation file, String reason) {
        GTLog.logger.error("Bad multimesh file {}: the machine is drawn as plain cubes: {}", file, reason);
    }
}
