package gregtech.client.renderer.look;

/** Tells whether a texture exists, as the resource packs or the test classpath hold it. */
@FunctionalInterface
public interface TextureProbe {

    /**
     * @param spriteId a namespaced sprite id, such as {@code gregtech:blocks/casings/voltage/lv/side}
     * @return whether the texture {@code assets/<namespace>/textures/<path>.png} exists
     */
    boolean has(String spriteId);

    /**
     * The sprite id of a renderer's texture: {@code basePath} may name its own namespace as {@code namespace:path},
     * and is GregTech's otherwise.
     *
     * @param basePath the renderer's base path
     * @param format   the texture path within the namespace, with {@code %s} for the base path
     */
    static String sprite(String basePath, String format) {
        String namespace = "gregtech";
        String path = basePath;
        String[] split = basePath.split(":");
        if (split.length == 2) {
            namespace = split[0];
            path = split[1];
        }
        return namespace + ':' + String.format(format, path);
    }
}
