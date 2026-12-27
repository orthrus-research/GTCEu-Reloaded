package gregtech.client.renderer.look;

import gregtech.api.GTValues;
import gregtech.api.look.LookKey;
import gregtech.api.look.Looks;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.Nullable;

/**
 * The looks that no cube renderer draws, such as a machine's parts that are not whole faces of its block, or the faces
 * of a crate and a drum: named by key in {@link Looks} as cube looks are and baked with them.
 */
@SideOnly(Side.CLIENT)
public final class ShapeLooks {

    private static final String GLASS = "gregtech:blocks/overlay/machine/overlay_screen_glass";
    /** The looks that stay; the meshes' are added as they are read. */
    private static final Map<String, CubeLook> FIXED = looks();

    private ShapeLooks() {}

    /** @return every shape look by key, in the keys' order */
    public static Map<String, CubeLook> all() {
        Map<String, CubeLook> looks = new TreeMap<>(FIXED);
        Meshes.all()
                .forEach((name, mesh) -> mesh.parts().forEach((part, faces) -> {
                    looks.put(MeshLook.key(name, part).key(), new MeshLook(mesh.sprites(), faces));
                    if (!mesh.unpainted().isEmpty()) {
                        looks.put(
                                MeshLook.unpaintedKey(name, part).key(),
                                new MeshLook(mesh.sprites(), mesh.unpainted(), faces));
                    }
                }));
        return Collections.unmodifiableMap(looks);
    }

    /** @return the shape look a key names, or {@code null} for a key that names none */
    public static @Nullable CubeLook find(LookKey key) {
        return all().get(key.key());
    }

    private static Map<String, CubeLook> looks() {
        Map<String, CubeLook> looks = new TreeMap<>();
        for (int tier = 0; tier < GTValues.VN.length; tier++) {
            String hull = TextureProbe.sprite(
                    "casings/voltage/" + GTValues.VN[tier].toLowerCase(Locale.ROOT), "blocks/%s/side");
            looks.put(Looks.QUANTUM_STORAGE_FRAMES.get(tier).key(), new QuantumFrameLook(GLASS, hull));
        }
        looks.put(
                Looks.QUANTUM_STORAGE_FRAME_CONNECTED.key(),
                new QuantumFrameLook(GLASS, "gregtech:blocks/casings/quantum/quantum_casing"));
        looks.put(Looks.PRIMITIVE_BLAST_FURNACE_LAVA.key(), new LavaLook("minecraft:blocks/lava_still"));
        looks.put(Looks.WOODEN_CRATE.key(), everySide("storage/crates/wooden_crate"));
        looks.put(Looks.METAL_CRATE.key(), everySide("storage/crates/metal_crate"));
        looks.put(Looks.WOODEN_DRUM.key(), topSideBottom("storage/drums/wooden_drum"));
        looks.put(Looks.DRUM.key(), topSideBottom("storage/drums/drum"));
        return Collections.unmodifiableMap(looks);
    }

    private static CubeLook everySide(String texture) {
        String sprite = TextureProbe.sprite(texture, "blocks/%s");
        return sided(sprite, sprite, sprite);
    }

    private static CubeLook topSideBottom(String folder) {
        return sided(
                TextureProbe.sprite(folder, "blocks/%s/top"),
                TextureProbe.sprite(folder, "blocks/%s/bottom"),
                TextureProbe.sprite(folder, "blocks/%s/side"));
    }

    private static CubeLook sided(String top, String bottom, String side) {
        return new SidedFaceLook(List.of(top, bottom, side), Arrays.asList(null, null, null));
    }
}
