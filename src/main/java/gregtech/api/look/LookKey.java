package gregtech.api.look;

import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;

/**
 * The name of a look, as code both sides run refers to it: a namespaced key such as
 * {@code gregtech:machines/electrolyzer}. The client binds each key to what it draws; a server never does, so naming a
 * look loads no client class.
 *
 * <p>A key of GregTech's namespace names the cube renderer registered under its path, and a key of another namespace
 * the one registered under the whole key, as {@code Textures.CUBE_RENDERER_REGISTRY} holds them.
 *
 * @param key the namespaced key
 */
public record LookKey(@NotNull String key) {

    private static final Pattern KEY = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");

    public LookKey {
        if (!KEY.matcher(key).matches()) {
            throw new IllegalArgumentException("A look key is a lowercase namespaced key: " + key);
        }
    }

    /** A key of GregTech's namespace. */
    public static @NotNull LookKey gregtech(@NotNull String path) {
        return new LookKey("gregtech:" + path);
    }

    public @NotNull String namespace() {
        return key.substring(0, key.indexOf(':'));
    }

    public @NotNull String path() {
        return key.substring(key.indexOf(':') + 1);
    }

    @Override
    public @NotNull String toString() {
        return key;
    }
}
