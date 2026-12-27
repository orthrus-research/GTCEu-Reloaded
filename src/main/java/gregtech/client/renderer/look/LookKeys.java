package gregtech.client.renderer.look;

import gregtech.api.look.LookKey;
import gregtech.client.renderer.ICubeRenderer;
import gregtech.client.renderer.texture.Textures;
import java.util.IdentityHashMap;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Binds look keys to the cube renderers that draw them, through the registry {@link Textures} keeps. Client code only:
 * a server that calls it loads {@link Textures}, which the dedicated-server game test fails on.
 */
public final class LookKeys {

    private LookKeys() {}

    /**
     * @return the renderer a key names
     * @throws IllegalStateException for a key no renderer is registered under
     */
    public static @NotNull ICubeRenderer renderer(@NotNull LookKey key) {
        ICubeRenderer renderer = find(key);
        if (renderer == null) {
            throw new IllegalStateException("No cube renderer is registered for the look " + key);
        }
        return renderer;
    }

    /** @return the renderer a key names, or {@code null} for a key no renderer is registered under */
    public static @Nullable ICubeRenderer find(@NotNull LookKey key) {
        String registered = "gregtech".equals(key.namespace()) ? key.path() : key.key();
        return Textures.CUBE_RENDERER_REGISTRY.get(registered);
    }

    @Nullable
    private static volatile Map<ICubeRenderer, LookKey> keys;

    /**
     * @return the key a renderer is registered under
     * @throws IllegalStateException for a renderer that is not registered
     */
    public static @NotNull LookKey keyOf(@NotNull ICubeRenderer renderer) {
        Map<ICubeRenderer, LookKey> byRenderer = keys;
        if (byRenderer == null || !byRenderer.containsKey(renderer)) {
            byRenderer = new IdentityHashMap<>();
            for (Map.Entry<String, ICubeRenderer> entry : Textures.CUBE_RENDERER_REGISTRY.entrySet()) {
                String name = entry.getKey();
                byRenderer.put(entry.getValue(), name.indexOf(':') >= 0 ? new LookKey(name) : LookKey.gregtech(name));
            }
            keys = byRenderer;
        }
        LookKey key = byRenderer.get(renderer);
        if (key == null) {
            throw new IllegalStateException("The cube renderer " + renderer + " is not registered");
        }
        return key;
    }
}
