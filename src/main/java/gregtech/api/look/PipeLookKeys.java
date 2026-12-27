package gregtech.api.look;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.jetbrains.annotations.NotNull;

/**
 * The keys of the pipe looks, as code both sides run names them: one for each kind of pipe and each way it draws its
 * faces. The client binds each to what that pipe draws; a server only names it.
 */
public final class PipeLookKeys {

    // a pipe's key is asked for on every draw of its item, so each is made once
    private static final Map<String, LookKey> FLUID = new ConcurrentHashMap<>();
    private static final Map<String, LookKey> WOOD_FLUID = new ConcurrentHashMap<>();
    private static final Map<String, LookKey> ITEM = new ConcurrentHashMap<>();
    private static final Map<String, LookKey> CABLE = new ConcurrentHashMap<>();
    private static final LookKey OPTICAL = LookKey.gregtech("pipes/optical/normal");
    private static final LookKey ACTIVE_OPTICAL = LookKey.gregtech("pipes/optical/normal/active");
    private static final LookKey LASER = LookKey.gregtech("pipes/laser/normal");
    private static final LookKey PAINTED_LASER = LookKey.gregtech("pipes/laser/normal/painted");

    private PipeLookKeys() {}

    /** A fluid pipe of a type, by the type's name, of wood or not. */
    public static @NotNull LookKey fluid(@NotNull String type, boolean wood) {
        Map<String, LookKey> keys = wood ? WOOD_FLUID : FLUID;
        LookKey key = keys.get(type);
        if (key != null) return key;
        return keys.computeIfAbsent(type, name -> LookKey.gregtech("pipes/fluid/" + name + (wood ? "/wood" : "")));
    }

    /** An item pipe of a type, by the type's name. */
    public static @NotNull LookKey item(@NotNull String type) {
        LookKey key = ITEM.get(type);
        return key != null ? key : ITEM.computeIfAbsent(type, name -> LookKey.gregtech("pipes/item/" + name));
    }

    /** A wire or cable of an insulation, by the insulation's name. */
    public static @NotNull LookKey cable(@NotNull String insulation) {
        LookKey key = CABLE.get(insulation);
        return key != null ? key : CABLE.computeIfAbsent(insulation, name -> LookKey.gregtech("pipes/cable/" + name));
    }

    /** An optical pipe, drawing its active overlay or not. */
    public static @NotNull LookKey optical(boolean active) {
        return active ? ACTIVE_OPTICAL : OPTICAL;
    }

    /** A laser pipe, painted or not. */
    public static @NotNull LookKey laser(boolean painted) {
        return painted ? PAINTED_LASER : LASER;
    }
}
