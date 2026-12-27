package gregtech.client.renderer.look;

/** Where a look's emissive faces are drawn, and how brightly; the client's settings and its emissive layer decide. */
public enum EmissivePolicy {
    /** In GTCEu's declared emissive layer, {@code gregtech:bloom}, fully lit. */
    DECLARED,
    /** In the game's {@code CUTOUT} layer, fully lit: OrthLib's render interface admitted no emissive layer. */
    FALLBACK,
    /**
     * With the other faces, in the game's {@code CUTOUT_MIPPED} layer and lit as they are: emissive textures are off
     * in the settings.
     */
    PLAIN
}
