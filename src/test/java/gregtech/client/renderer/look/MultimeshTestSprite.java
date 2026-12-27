package gregtech.client.renderer.look;

import net.minecraft.client.renderer.texture.TextureAtlasSprite;

/** A sprite of its own name at one place of the atlas. */
final class MultimeshTestSprite extends TextureAtlasSprite {

    MultimeshTestSprite(String name) {
        super(name);
        setIconWidth(16);
        setIconHeight(16);
        initSprite(256, 256, 32, 48, false);
    }
}
