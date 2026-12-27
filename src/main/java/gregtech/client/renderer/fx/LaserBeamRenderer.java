package gregtech.client.renderer.fx;

import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.Nullable;

@SideOnly(Side.CLIENT)
public class LaserBeamRenderer {

    /**
     * Render the Laser Beam.
     *
     * @param texture         body texture id.
     * @param headTexture     head texture id. wont render the head texture if -1.
     * @param direction       direction and length vector of laser beam.
     * @param cameraDirection Vector from the eye to the origin position of the laser.
     *                        <p>
     *                        if NULL, a 3D laser rendering will be simulated by two quads (perpendicular to each other)
     *                        </p>
     *                        <p>
     *                        else render normal vertical quad.
     *                        </p>
     * @param beamHeight      beam width.
     * @param headWidth       head width.
     * @param alpha           alpha.
     * @param offset          offset of the UV texture.
     */
    public static void renderRawBeam(
            int texture,
            int headTexture,
            Vec3d direction,
            @Nullable Vec3d cameraDirection,
            double beamHeight,
            double headWidth,
            float alpha,
            double offset) {
        // TODO trick here. should be more strict in the future.
        if (direction.x == direction.z && direction.x == 0) {
            direction = direction.add(0.001, 0, 0.001);
        }
        if (texture != -1) {
            GlStateManager.bindTexture(texture);
        }

        double distance = direction.length();
        double start = Math.min(headWidth, distance * headWidth);
        distance -= start;

        float degree = (float) Math.toDegrees(angle(new Vec3d(direction.x, 0, -direction.z), new Vec3d(1, 0, 0)));
        if (direction.z > 0) {
            degree = -degree;
        }

        GlStateManager.pushMatrix();
        GlStateManager.rotate(degree, 0.0F, 1.0F, 0.0F);
        GlStateManager.rotate(90 - (float) Math.toDegrees(angle(direction, new Vec3d(0, 1, 0))), 0, 0, 1);
        Tessellator tessellator = Tessellator.getInstance();
        BufferBuilder bufferbuilder = tessellator.getBuffer();
        if (cameraDirection != null) {
            // Linear algebra drives me crazy
            Vec3d projected = direction.scale(cameraDirection.dotProduct(direction) / direction.lengthSquared());
            Vec3d v1 = projected.subtract(cameraDirection);
            Vec3d v2 = new Vec3d(0, 1, 0).crossProduct(direction);
            float rowX = (float) Math.toDegrees(angle(v1, v2));
            if (v1.add(v2).y < 0) rowX = -rowX;
            GlStateManager.rotate(rowX, 1.0F, 0.0F, 0.0F);
            GlStateManager.glNormal3f(0.0F, 0.0F, 1);
            bufferbuilder.begin(7, DefaultVertexFormats.POSITION_TEX_COLOR);
            bufferbuilder
                    .pos(distance, -beamHeight, 0)
                    .tex(offset + distance, 0)
                    .color(1.0f, 1.0f, 1.0f, alpha)
                    .endVertex();
            bufferbuilder
                    .pos(start, -beamHeight, 0)
                    .tex(offset, 0)
                    .color(1.0f, 1.0f, 1.0f, alpha)
                    .endVertex();
            bufferbuilder
                    .pos(start, beamHeight, 0)
                    .tex(offset, 1)
                    .color(1.0f, 1.0f, 1.0f, alpha)
                    .endVertex();
            bufferbuilder
                    .pos(distance, beamHeight, 0)
                    .tex(offset + distance, 1)
                    .color(1.0f, 1.0f, 1.0f, alpha)
                    .endVertex();
            tessellator.draw();
            if (headTexture != -1) { // head
                GlStateManager.bindTexture(headTexture);
                GlStateManager.glNormal3f(0.0F, 0.0F, 1);
                bufferbuilder.begin(7, DefaultVertexFormats.POSITION_TEX_COLOR);
                bufferbuilder
                        .pos(start, -beamHeight, 0)
                        .tex(1, 0)
                        .color(1.0f, 1.0f, 1.0f, alpha)
                        .endVertex();
                bufferbuilder
                        .pos(0, -beamHeight, 0)
                        .tex(0, 0)
                        .color(1.0f, 1.0f, 1.0f, alpha)
                        .endVertex();
                bufferbuilder
                        .pos(0, beamHeight, 0)
                        .tex(0, 1)
                        .color(1.0f, 1.0f, 1.0f, alpha)
                        .endVertex();
                bufferbuilder
                        .pos(start, beamHeight, 0)
                        .tex(1, 1)
                        .color(1.0f, 1.0f, 1.0f, alpha)
                        .endVertex();
                tessellator.draw();
                GlStateManager.glNormal3f(0.0F, 0.0F, 1);
                bufferbuilder.begin(7, DefaultVertexFormats.POSITION_TEX_COLOR);
                bufferbuilder
                        .pos(distance + start, -beamHeight, 0)
                        .tex(0, 0)
                        .color(1.0f, 1.0f, 1.0f, alpha)
                        .endVertex();
                bufferbuilder
                        .pos(distance, -beamHeight, 0)
                        .tex(1, 0)
                        .color(1.0f, 1.0f, 1.0f, alpha)
                        .endVertex();
                bufferbuilder
                        .pos(distance, beamHeight, 0)
                        .tex(1, 1)
                        .color(1.0f, 1.0f, 1.0f, alpha)
                        .endVertex();
                bufferbuilder
                        .pos(distance + start, beamHeight, 0)
                        .tex(0, 1)
                        .color(1.0f, 1.0f, 1.0f, alpha)
                        .endVertex();
                tessellator.draw();
            }
        } else {
            for (int i = 0; i < 2; ++i) {
                GlStateManager.rotate(90.0F, 1.0F, 0.0F, 0.0F);
                GlStateManager.glNormal3f(0.0F, 0.0F, 1);
                bufferbuilder.begin(7, DefaultVertexFormats.POSITION_TEX_COLOR);
                bufferbuilder
                        .pos(distance, -beamHeight, 0)
                        .tex(offset + distance, 0)
                        .color(1.0f, 1.0f, 1.0f, alpha)
                        .endVertex();
                bufferbuilder
                        .pos(start, -beamHeight, 0)
                        .tex(offset, 0)
                        .color(1.0f, 1.0f, 1.0f, alpha)
                        .endVertex();
                bufferbuilder
                        .pos(start, beamHeight, 0)
                        .tex(offset, 1)
                        .color(1.0f, 1.0f, 1.0f, alpha)
                        .endVertex();
                bufferbuilder
                        .pos(distance, beamHeight, 0)
                        .tex(offset + distance, 1)
                        .color(1.0f, 1.0f, 1.0f, alpha)
                        .endVertex();
                tessellator.draw();
            }

            if (headTexture != -1) { // head
                GlStateManager.bindTexture(headTexture);
                for (int i = 0; i < 2; ++i) {
                    GlStateManager.rotate(90.0F, 1.0F, 0.0F, 0.0F);
                    GlStateManager.glNormal3f(0.0F, 0.0F, 1);
                    bufferbuilder.begin(7, DefaultVertexFormats.POSITION_TEX_COLOR);
                    bufferbuilder
                            .pos(start, -beamHeight, 0)
                            .tex(1, 0)
                            .color(1.0f, 1.0f, 1.0f, alpha)
                            .endVertex();
                    bufferbuilder
                            .pos(0, -beamHeight, 0)
                            .tex(0, 0)
                            .color(1.0f, 1.0f, 1.0f, alpha)
                            .endVertex();
                    bufferbuilder
                            .pos(0, beamHeight, 0)
                            .tex(0, 1)
                            .color(1.0f, 1.0f, 1.0f, alpha)
                            .endVertex();
                    bufferbuilder
                            .pos(start, beamHeight, 0)
                            .tex(1, 1)
                            .color(1.0f, 1.0f, 1.0f, alpha)
                            .endVertex();
                    tessellator.draw();
                }
                for (int i = 0; i < 2; ++i) { // tail
                    GlStateManager.rotate(90.0F, 1.0F, 0.0F, 0.0F);
                    GlStateManager.glNormal3f(0.0F, 0.0F, 1);
                    bufferbuilder.begin(7, DefaultVertexFormats.POSITION_TEX_COLOR);
                    bufferbuilder
                            .pos(distance + start, -beamHeight, 0)
                            .tex(0, 0)
                            .color(1.0f, 1.0f, 1.0f, alpha)
                            .endVertex();
                    bufferbuilder
                            .pos(distance, -beamHeight, 0)
                            .tex(1, 0)
                            .color(1.0f, 1.0f, 1.0f, alpha)
                            .endVertex();
                    bufferbuilder
                            .pos(distance, beamHeight, 0)
                            .tex(1, 1)
                            .color(1.0f, 1.0f, 1.0f, alpha)
                            .endVertex();
                    bufferbuilder
                            .pos(distance + start, beamHeight, 0)
                            .tex(0, 1)
                            .color(1.0f, 1.0f, 1.0f, alpha)
                            .endVertex();
                    tessellator.draw();
                }
            }
        }
        GlStateManager.popMatrix();
    }

    /** The angle between {@code a} and {@code b} in radians, from 0 to pi. */
    private static double angle(Vec3d a, Vec3d b) {
        return Math.acos(MathHelper.clamp(a.dotProduct(b) / (a.length() * b.length()), -1, 1));
    }
}
