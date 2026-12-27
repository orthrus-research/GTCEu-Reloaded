package gregtech.client.renderer.look;

import dev.orthlib.api.geometry.Point3;
import gregtech.api.look.LookKey;
import gregtech.api.look.MachineLook;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.common.ConfigHolder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.util.EnumFacing;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * The look of one part of a {@link MeshFile}: its faces for the state, turned from north to the state's front. It reads
 * no world and no machine. A mesh with {@code unpainted} sprites has each part twice, under a key for each.
 */
@SideOnly(Side.CLIENT)
public final class MeshLook implements CubeLook {

    /** The keys each mesh's parts are drawn by, for each choice of plates: made once, as items ask on every draw. */
    private static final Map<String, LookKey[][]> CHOICES = choices();

    /** Every key of every mesh there is. */
    private static final Set<String> KEYS = CHOICES.values().stream()
            .flatMap(Arrays::stream)
            .flatMap(Arrays::stream)
            .map(LookKey::key)
            .collect(Collectors.toUnmodifiableSet());

    /** The key of each part's unpainted look, by the key of its painted one: made once, as items ask on every draw. */
    private static final Map<String, LookKey> UNPAINTED = unpaintedKeys();

    private final Map<String, String> sprites;
    private final Map<String, String> unpainted;
    private final List<MeshFile.Face> faces;

    MeshLook(Map<String, String> sprites, List<MeshFile.Face> faces) {
        this(sprites, Map.of(), faces);
    }

    /** A look that draws the sprites of {@code unpainted} in place of those of their keys, with no tint. */
    MeshLook(Map<String, String> sprites, Map<String, String> unpainted, List<MeshFile.Face> faces) {
        this.sprites = sprites;
        this.unpainted = unpainted;
        this.faces = faces;
    }

    /**
     * Adds a mesh's parts to a machine's look, where the looks baked last hold them. A mesh read since that bake is
     * not drawn until the next one.
     */
    public static boolean add(
            MachineLook.Builder look,
            String mesh,
            EnumFacing front,
            boolean active,
            boolean working,
            boolean frontCovered,
            boolean topCovered) {
        LookCatalog.Baked baked = LookCatalog.baked();
        LookKey[][] choices = CHOICES.get(mesh);
        if (baked == null || choices == null) return false;
        LookKey[] keys = choices[choice(frontCovered, topCovered)];
        for (LookKey key : keys) {
            if (!baked.shapes().containsKey(key.key())) return false;
        }
        for (LookKey key : keys) look.add(key, front, active, working);
        return true;
    }

    private static int choice(boolean frontCovered, boolean topCovered) {
        return (frontCovered ? 1 : 0) | (topCovered ? 2 : 0);
    }

    private static Map<String, LookKey[][]> choices() {
        Map<String, LookKey[][]> byMesh = new HashMap<>();
        for (String mesh : Meshes.NAMES) {
            LookKey[][] choices = new LookKey[4][];
            for (int i = 0; i < choices.length; i++) {
                choices[i] = parts((i & 1) != 0, (i & 2) != 0).stream()
                        .map(part -> key(mesh, part))
                        .toArray(LookKey[]::new);
            }
            byMesh.put(mesh, choices);
        }
        return Map.copyOf(byMesh);
    }

    /**
     * The key a machine's look entry is drawn by under its paint colour. A machine has no paint of its own while the
     * colour it would draw is the mod's built-in default, so one sprayed with exactly that colour draws unpainted too.
     * A changed {@code defaultPaintingColor} setting is a paint like any other.
     *
     * @param paint the machine's paint colour, as {@code 0xRRGGBB}
     * @return the key of the unpainted look where the machine is unpainted and the looks hold one, else {@code key}
     */
    static LookKey drawn(LookCatalog.Baked baked, LookKey key, int paint) {
        if (paint != ConfigHolder.DEFAULT_PAINTING_COLOR) return key;
        LookKey plain = UNPAINTED.get(key.key());
        return plain != null && baked.shapes().containsKey(plain.key()) ? plain : key;
    }

    private static Map<String, LookKey> unpaintedKeys() {
        Map<String, LookKey> keys = new HashMap<>();
        for (String mesh : Meshes.NAMES) {
            for (String part : MeshFile.PARTS) keys.put(key(mesh, part).key(), unpaintedKey(mesh, part));
        }
        return Map.copyOf(keys);
    }

    /** @return the key of a part of a mesh's look on an unpainted machine */
    static LookKey unpaintedKey(String mesh, String part) {
        return LookKey.gregtech("mesh/" + mesh + "/unpainted/" + part);
    }

    /**
     * @return whether a machine's look draws a mesh: it differs from what the machine's drawing gives, its cube look, on
     *         purpose
     */
    static boolean isMeshed(MachineLook look) {
        return look.entries().stream()
                .anyMatch(entry -> KEYS.contains(entry.key().key()));
    }

    /** @return whether a machine, described with no world, draws a mesh */
    static boolean isMeshed(MetaTileEntity machine) {
        MachineLook.Builder builder = new MachineLook.Builder();
        try {
            machine.describeOwnLook(builder);
        } catch (RuntimeException e) {
            return false; // the parity probes say what cannot be described
        }
        return isMeshed(builder.build(machine, false, 0x3F, 0));
    }

    /** @return the key of a part of a mesh's look */
    public static LookKey key(String mesh, String part) {
        return LookKey.gregtech("mesh/" + mesh + '/' + part);
    }

    /**
     * @return the parts a machine draws: a plate over its front or its top where something sits on that side, and the
     *         opening where nothing does
     */
    public static List<String> parts(boolean frontCovered, boolean topCovered) {
        return List.of("body", frontCovered ? "front_plate" : "front_open", topCovered ? "top_plate" : "top_open");
    }

    @Override
    public void describe(LookState state, LookSink sink) {
        boolean working = state.active() && state.workingEnabled();
        int turns = turns(state.front());
        for (MeshFile.Face face : faces) {
            if (face.active() != null && face.active() != working) continue;
            List<Point3> corners = new ArrayList<>(4);
            for (Point3 corner : face.corners()) {
                // turning can bring corners together that the float precision of the bake tells apart no longer
                Point3 turned = LookSink.turn(corner, EnumFacing.Axis.Y, turns);
                corners.add(MeshFile.atFloats(turned.x(), turned.y(), turned.z()));
            }
            String sprite = unpainted.get(face.sprite());
            LookSink.Surface surface = face.surface();
            if (sprite == null) {
                sprite = sprites.get(face.sprite());
            } else if (surface == LookSink.Surface.PAINT) {
                surface = LookSink.Surface.PLAIN;
            }
            sink.quad(corners, face.uvs(), sprite, surface, turn(face.cull(), turns));
        }
    }

    /** The quarter turns about the upward axis that take north to a front; none for a front that is not level. */
    static int turns(EnumFacing front) {
        return switch (front) {
            case WEST -> 1;
            case SOUTH -> 2;
            case EAST -> 3;
            default -> 0;
        };
    }

    private static EnumFacing turn(EnumFacing side, int turns) {
        if (side == null || side.getAxis() == EnumFacing.Axis.Y) return side;
        for (int i = 0; i < turns; i++) side = side.rotateYCCW();
        return side;
    }
}
