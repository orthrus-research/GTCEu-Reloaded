package gregtech.client.renderer.look;

import static gregtech.client.renderer.look.PipeLook.COLOUR;
import static gregtech.client.renderer.look.PipeLook.INSULATION;
import static gregtech.client.renderer.look.PipeLook.layer;

import gregtech.api.look.LookKey;
import gregtech.api.look.PipeLookKeys;
import gregtech.common.pipelike.cable.Insulation;
import gregtech.common.pipelike.fluidpipe.FluidPipeType;
import gregtech.common.pipelike.itempipe.ItemPipeType;
import gregtech.common.pipelike.laser.LaserPipeType;
import gregtech.common.pipelike.optical.OpticalPipeType;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.jetbrains.annotations.Nullable;

/**
 * Every pipe look by key: what each kind of pipe draws on its faces, as the five pipe renderers drew it. Sprites are
 * named by id, so the table is made and checked without a client.
 */
public final class PipeLooks {

    private static final String PIPE = "gregtech:blocks/pipe/";
    private static final String SIDE = PIPE + "pipe_side";
    private static final Set<FluidPipeType> WOOD_INSIDES =
            EnumSet.of(FluidPipeType.SMALL, FluidPipeType.NORMAL, FluidPipeType.LARGE);
    private static final Map<String, PipeLook> LOOKS = looks();

    private PipeLooks() {}

    /** @return every pipe look by key, in the keys' order */
    public static Map<String, PipeLook> all() {
        return LOOKS;
    }

    /** @return the pipe look a key names, or {@code null} for a key that names none */
    public static @Nullable PipeLook find(LookKey key) {
        return LOOKS.get(key.key());
    }

    private static Map<String, PipeLook> looks() {
        Map<String, PipeLook> looks = new TreeMap<>();
        for (FluidPipeType type : FluidPipeType.VALUES) {
            String inside = PIPE + "pipe_" + type.name + "_in";
            looks.put(
                    PipeLookKeys.fluid(type.name, false).key(),
                    plain(List.of(layer(inside, COLOUR)), List.of(layer(SIDE, COLOUR)), type.thickness));
            String woodInside = WOOD_INSIDES.contains(type) ? inside + "_wood" : inside;
            looks.put(
                    PipeLookKeys.fluid(type.name, true).key(),
                    plain(
                            List.of(layer(woodInside, COLOUR)),
                            List.of(layer(PIPE + "pipe_side_wood", COLOUR)),
                            type.thickness));
        }
        for (ItemPipeType type : ItemPipeType.VALUES) {
            String inside = PIPE + "pipe_" + type.getSizeForTexture() + "_in";
            List<PipeLook.Layer> side = type.isRestrictive()
                    ? List.of(layer(SIDE, COLOUR), layer(PIPE + "pipe_restrictive", -1))
                    : List.of(layer(SIDE, COLOUR));
            looks.put(
                    PipeLookKeys.item(type.name).key(),
                    plain(List.of(layer(inside, COLOUR)), side, type.getThickness()));
        }
        String wire = "gregtech:blocks/cable/wire";
        String sheath = "gregtech:blocks/cable/insulation_5";
        for (Insulation insulation : Insulation.VALUES) {
            PipeLook look;
            if (insulation.insulationLevel == -1) {
                look = plain(List.of(layer(wire, COLOUR)), List.of(layer(wire, COLOUR)), insulation.thickness);
            } else {
                String ends = "gregtech:blocks/cable/insulation_" + insulation.insulationLevel;
                look = new PipeLook(
                        List.of(layer(wire, COLOUR), layer(ends, INSULATION)),
                        List.of(layer(sheath, INSULATION)),
                        List.of(layer(sheath, INSULATION)),
                        null,
                        insulation.thickness);
            }
            looks.put(PipeLookKeys.cable(insulation.name).key(), look);
        }
        float optical = OpticalPipeType.NORMAL.getThickness();
        for (boolean active : new boolean[] {false, true}) {
            String overlay = PIPE + "pipe_optical_side_overlay" + (active ? "_active" : "");
            looks.put(
                    PipeLookKeys.optical(active).key(),
                    plain(
                            List.of(layer(PIPE + "pipe_optical_in", COLOUR)),
                            List.of(layer(PIPE + "pipe_optical_side", -1), layer(overlay, COLOUR)),
                            optical));
        }
        float laser = LaserPipeType.NORMAL.getThickness();
        String emissive = PIPE + "pipe_laser_side_overlay_emissive";
        for (boolean painted : new boolean[] {false, true}) {
            List<PipeLook.Layer> side = painted
                    ? List.of(layer(PIPE + "pipe_laser_side", -1), layer(PIPE + "pipe_laser_side_overlay", COLOUR))
                    : List.of(layer(PIPE + "pipe_laser_side", -1));
            looks.put(
                    PipeLookKeys.laser(painted).key(),
                    new PipeLook(List.of(layer(PIPE + "pipe_laser_in", COLOUR)), side, null, emissive, laser));
        }
        return Collections.unmodifiableMap(looks);
    }

    private static PipeLook plain(List<PipeLook.Layer> open, List<PipeLook.Layer> side, float thickness) {
        return new PipeLook(open, side, null, null, thickness);
    }
}
