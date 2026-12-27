package gregtech.client.renderer.look;

import gregtech.api.GTValues;
import gregtech.api.look.MachineMeshes;
import gregtech.api.util.GTLog;
import gregtech.common.ConfigHolder;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import net.minecraft.client.Minecraft;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.Nullable;

/**
 * The meshes machines draw, read from {@code assets/gregtech/meshes} when the block atlas is stitched, so that a
 * resource pack can replace one and every resource reload reads them again. A file that is missing or bad, or that names
 * a texture that is missing or cannot be stitched, is logged and left out: its machine keeps the look of its class.
 */
@SideOnly(Side.CLIENT)
public final class Meshes {

    /** The meshes there are, by name: the macerator's, and one for each tier above its first. */
    static final List<String> NAMES = IntStream.rangeClosed(GTValues.LV, GTValues.OpV)
            .mapToObj(tier -> MachineMeshes.tierName("macerator", tier))
            .toList();

    private static volatile Map<String, MeshFile> usable = Map.of();

    private Meshes() {}

    /** Where resource files are read from. */
    @FunctionalInterface
    public interface Source {

        InputStream open(ResourceLocation file) throws IOException;
    }

    /** @return the game's resources, resource packs included */
    public static Source resources() {
        return file ->
                Minecraft.getMinecraft().getResourceManager().getResource(file).getInputStream();
    }

    /**
     * Reads every mesh again, replacing those read before. With three-dimensional machines turned off none is read, so
     * every machine keeps its cube look.
     */
    public static void load(Source source) {
        Map<String, MeshFile> read = new LinkedHashMap<>();
        List<String> names = ConfigHolder.client.enableThreeDimensionalMachines ? NAMES : List.of();
        Reading reading = new Reading(source);
        for (String name : names) {
            MeshFile mesh = reading.read(file(name));
            if (mesh != null) read.put(name, mesh);
        }
        usable = Map.copyOf(read);
    }

    /**
     * Leaves out the meshes with a sprite the atlas could not take, such as a texture file that is no picture.
     *
     * @param stitched whether the atlas holds a sprite
     */
    public static void keepStitched(Predicate<String> stitched) {
        Map<String, MeshFile> kept = new LinkedHashMap<>(usable);
        usable.forEach((name, mesh) -> mesh.textures()
                .filter(stitched.negate())
                .findFirst()
                .ifPresent(sprite -> {
                    refuse(file(name), "the texture " + sprite + " could not be loaded");
                    kept.remove(name);
                }));
        usable = Map.copyOf(kept);
    }

    /** @return every sprite the meshes draw, for the atlas: no renderer registers them */
    public static Set<String> sprites() {
        Set<String> sprites = new LinkedHashSet<>();
        usable.values().forEach(mesh -> mesh.textures().forEach(sprites::add));
        return sprites;
    }

    /** @return the mesh of a name, or {@code null} where it is left out */
    static @Nullable MeshFile find(String name) {
        return usable.get(name);
    }

    /** @return the meshes that can be drawn, by name */
    static Map<String, MeshFile> all() {
        return usable;
    }

    /** Reads and checks a mesh file, or logs why it cannot be drawn and returns {@code null}. */
    static @Nullable MeshFile read(Source source, ResourceLocation file) {
        return new Reading(source).read(file);
    }

    /** One reading of mesh files, which shares what a parent holds among the files that name it. */
    private static final class Reading {

        private final Source source;
        private final Map<ResourceLocation, MeshFile> parsed = new HashMap<>();
        private final Set<Map<String, List<MeshFile.Face>>> described =
                Collections.newSetFromMap(new IdentityHashMap<>());

        private Reading(Source source) {
            this.source = source;
        }

        @Nullable
        MeshFile read(ResourceLocation file) {
            try {
                MeshFile mesh = parse(
                        file, name -> parent(new ResourceLocation(file.getNamespace(), "meshes/" + name + ".json")));
                mesh.textures().forEach(sprite -> checkTexture(source, new ResourceLocation(sprite)));
                if (described.add(mesh.parts())) describe(mesh);
                return mesh;
            } catch (FileNotFoundException e) {
                refuse(file, "there is no such file");
            } catch (IOException | RuntimeException e) {
                refuse(file, e.toString());
            }
            return null;
        }

        private MeshFile parent(ResourceLocation file) {
            try {
                return parse(file, null);
            } catch (IOException | RuntimeException e) {
                throw new IllegalArgumentException("parent " + file + ": " + e);
            }
        }

        /** A file without a parent is parsed once; one with a parent is put together on each call. */
        private MeshFile parse(ResourceLocation file, @Nullable Function<String, MeshFile> parents) throws IOException {
            MeshFile known = parsed.get(file);
            if (known != null) return known;
            boolean[] hasParent = new boolean[1];
            try (InputStream stream = source.open(file)) {
                MeshFile mesh = MeshFile.parse(
                        new InputStreamReader(stream, StandardCharsets.UTF_8),
                        parents == null
                                ? null
                                : name -> {
                                    hasParent[0] = true;
                                    return parents.apply(name);
                                });
                if (!hasParent[0]) parsed.put(file, mesh);
                return mesh;
            }
        }
    }

    static void checkTexture(Source source, ResourceLocation sprite) {
        ResourceLocation texture = new ResourceLocation(sprite.getNamespace(), "textures/" + sprite.getPath() + ".png");
        try (InputStream ignored = source.open(texture)) {
            // there is such a file; whether it is a picture, the stitch says
        } catch (IOException e) {
            throw new IllegalArgumentException("missing texture " + texture);
        }
    }

    /** Describes every part as the bake will, so that a part the bake would refuse is found here. */
    private static void describe(MeshFile mesh) {
        for (List<MeshFile.Face> faces : mesh.parts().values()) {
            MeshLook look = new MeshLook(mesh.sprites(), faces);
            for (EmissivePolicy policy : EmissivePolicy.values()) {
                for (LookState state : LookState.ALL) {
                    LookSink sink = new LookSink(policy);
                    look.describe(state, sink);
                    sink.parts();
                }
            }
        }
    }

    private static ResourceLocation file(String name) {
        return new ResourceLocation(GTValues.MODID, "meshes/" + name + ".json");
    }

    private static void refuse(ResourceLocation file, String reason) {
        GTLog.logger.error("Bad mesh file {}: the machine keeps its cube look: {}", file, reason);
    }
}
