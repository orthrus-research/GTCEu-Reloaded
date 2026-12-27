package gregtech.client.renderer.look;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockFaceUV;
import net.minecraft.client.renderer.block.model.BlockPartFace;
import net.minecraft.client.renderer.block.model.FaceBakery;
import net.minecraft.client.renderer.block.model.ItemCameraTransforms;
import net.minecraft.client.renderer.block.model.ItemOverrideList;
import net.minecraft.client.renderer.block.model.ModelRotation;
import net.minecraft.client.renderer.block.model.SimpleBakedModel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.EnumFacing;
import org.lwjgl.util.vector.Vector3f;

/** A cube of one quad to a side, baked as the game bakes its block models. */
final class MultimeshTestCube extends SimpleBakedModel {

    final Map<EnumFacing, List<BakedQuad>> sides;

    MultimeshTestCube() {
        this(sides());
    }

    MultimeshTestCube(Map<EnumFacing, List<BakedQuad>> sides) {
        super(
                List.of(),
                sides,
                true,
                true,
                new MultimeshTestSprite("cube"),
                ItemCameraTransforms.DEFAULT,
                ItemOverrideList.NONE);
        this.sides = sides;
    }

    private static Map<EnumFacing, List<BakedQuad>> sides() {
        Map<EnumFacing, List<BakedQuad>> sides = new HashMap<>();
        for (EnumFacing side : EnumFacing.VALUES) {
            sides.put(
                    side,
                    List.of(quad(new MultimeshTestSprite("cube"), side, 0, 16, new float[] {0, 0, 16, 16}, 0, -1)));
        }
        return sides;
    }

    /**
     * A quad on a side of a block, whole along the side's first direction and from {@code low} to {@code high} of 16
     * along the last of x, y and z that lies on the side.
     *
     * @param places   left, top, right and bottom on the sprite, in sixteenths, as a block model gives them
     * @param rotation the turn of the texture that a block model gives, in degrees
     */
    static BakedQuad quad(
            TextureAtlasSprite sprite, EnumFacing side, float low, float high, float[] places, int rotation, int tint) {
        boolean flat = side.getAxis() == EnumFacing.Axis.Z;
        return new FaceBakery()
                .makeBakedQuad(
                        flat ? new Vector3f(0, low, 0) : new Vector3f(0, 0, low),
                        flat ? new Vector3f(16, high, 16) : new Vector3f(16, 16, high),
                        new BlockPartFace(side, tint, "side", new BlockFaceUV(places, rotation)),
                        sprite,
                        side,
                        ModelRotation.X0_Y0,
                        null,
                        false,
                        true);
    }
}
