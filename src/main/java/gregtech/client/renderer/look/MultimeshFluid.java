package gregtech.client.renderer.look;

import dev.orthlib.api.mesh.PartLayer;
import dev.orthlib.api.render.GameLayer;
import java.util.List;
import java.util.function.Function;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * What the faces of a tank show of the fluid in it.
 *
 * @param casing the fluid's still sprite on every side, translucent, as the catalog takes a casing
 * @param colour what multiplies the sprite's colour, as {@code 0xAARRGGBB}
 * @param light  the block light the faces have at least, 0 to 15
 */
@SideOnly(Side.CLIENT)
record MultimeshFluid(MultimeshCatalog.Casing casing, int colour, int light) {

    /**
     * @param sprites the atlas's sprite for a sprite id, the missing sprite for one it does not have
     * @param missing the sprite of a fluid without a still sprite
     */
    static MultimeshFluid of(
            FluidStack stack, Function<String, TextureAtlasSprite> sprites, TextureAtlasSprite missing) {
        Fluid fluid = stack.getFluid();
        ResourceLocation still = fluid.getStill(stack);
        TextureAtlasSprite sprite = still == null ? missing : sprites.apply(still.toString());
        List<MultimeshCatalog.Shown> shown = List.of(new MultimeshCatalog.Shown(
                new MultimeshCatalog.Look(sprite, PartLayer.game(GameLayer.TRANSLUCENT), -1, 0, true), List.of()));
        int colour = fluid.getColor(stack);
        // a colour without an alpha is meant to be opaque
        if (colour >>> 24 == 0) colour |= 0xFF000000;
        int light = Math.max(0, Math.min(15, fluid.getLuminosity(stack)));
        return new MultimeshFluid(MultimeshCatalog.Casing.of(side -> shown), colour, light);
    }
}
