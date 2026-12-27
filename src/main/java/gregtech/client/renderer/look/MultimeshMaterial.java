package gregtech.client.renderer.look;

import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.Nullable;

/**
 * How faces are drawn.
 *
 * @param sprite the atlas sprite, {@link #CASING} for the casing the machine is built from, or {@link #FLUID} for the
 *               fluid in a tank
 * @param role   whether it takes the machine's colour, and whether it glows
 * @param tint   the colour that multiplies the sprite's, as {@code 0xRRGGBB}, or {@code null}
 * @param layer  its layer; a glowing material has its own and keeps {@link Layer#SOLID} here, and a fluid is always
 *               translucent
 * @param tank   the name of the tank of a {@link #FLUID}, or {@code null} for the others
 */
@SideOnly(Side.CLIENT)
record MultimeshMaterial(
        String sprite,
        LookSink.Surface role,
        @Nullable Integer tint,
        Layer layer,
        @Nullable String tank) {

    static final String CASING = "@casing";
    static final String FLUID = "@fluid";

    boolean casing() {
        return sprite.equals(CASING);
    }

    boolean fluid() {
        return sprite.equals(FLUID);
    }

    enum Layer {
        SOLID,
        CUTOUT,
        TRANSLUCENT
    }
}
