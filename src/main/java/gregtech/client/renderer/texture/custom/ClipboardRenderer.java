package gregtech.client.renderer.texture.custom;

import codechicken.lib.render.CCRenderState;
import codechicken.lib.render.pipeline.IVertexOperation;
import codechicken.lib.vec.Cuboid6;
import codechicken.lib.vec.Matrix4;
import codechicken.lib.vec.Rotation;
import gregtech.api.mui.GTGuiTextures;
import gregtech.client.renderer.texture.Textures;
import gregtech.client.texture.IconRegistrar;
import gregtech.common.items.behaviors.ClipboardBehavior;
import gregtech.common.metatileentities.MetaTileEntityClipboard;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.NotNull;

public class ClipboardRenderer implements IconRegistrar {

    private static final List<EnumFacing> rotations =
            Arrays.asList(EnumFacing.NORTH, EnumFacing.WEST, EnumFacing.SOUTH, EnumFacing.EAST);

    @SideOnly(Side.CLIENT)
    private static HashMap<Cuboid6, TextureAtlasSprite> boxTextureMap;

    @SideOnly(Side.CLIENT)
    private TextureAtlasSprite[] textures;

    public ClipboardRenderer() {
        if (FMLCommonHandler.instance().getSide().isClient()) {
            boxTextureMap = new HashMap<>();
            textures = new TextureAtlasSprite[3];
        }
        Textures.iconRegisters.add(this);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void registerIcons(@NotNull TextureMap textureMap) {
        this.textures[0] = textureMap.registerSprite(new ResourceLocation("gregtech:blocks/clipboard/wood"));
        boxTextureMap.put(Boxes.BOARD, this.textures[0]);
        this.textures[1] = textureMap.registerSprite(new ResourceLocation("gregtech:blocks/clipboard/clip"));
        boxTextureMap.put(Boxes.CLIP, this.textures[1]);
        boxTextureMap.put(Boxes.GRASP, this.textures[1]);
        this.textures[2] = textureMap.registerSprite(new ResourceLocation("gregtech:blocks/clipboard/page"));
        boxTextureMap.put(Boxes.PAGE, this.textures[2]);
    }

    @SideOnly(Side.CLIENT)
    public static void renderBoard(
            CCRenderState renderState,
            Matrix4 translation,
            IVertexOperation[] pipeline,
            EnumFacing rotation,
            MetaTileEntityClipboard clipboard,
            float partialTicks) {
        translation.translate(0.5, 0.5, 0.5);
        translation.rotate(Math.toRadians(90.0 * rotations.indexOf(rotation)), Rotation.axes[1]);
        translation.translate(-0.5, -0.5, -0.5);
        World world = clipboard.getWorld();
        if (world != null) renderState.setBrightness(world, clipboard.getPos());
        // Render Clipboard
        for (EnumFacing renderSide : EnumFacing.VALUES) {
            boxTextureMap.forEach((box, sprite) ->
                    Textures.renderFace(renderState, translation, pipeline, renderSide, box, sprite, null));
        }
    }

    @SideOnly(Side.CLIENT)
    public static void renderGUI(
            double x, double y, double z, EnumFacing rotation, MetaTileEntityClipboard clipboard, float partialTicks) {
        GlStateManager.color(1, 1, 1, 1);
        GlStateManager.pushMatrix();
        float lastBrightnessX = OpenGlHelper.lastBrightnessX;
        float lastBrightnessY = OpenGlHelper.lastBrightnessY;

        float lx = 240, ly = 240;
        World world = clipboard.getWorld();
        if (world != null) {
            int light = world.getCombinedLight(clipboard.getPos(), 0);

            lx = (float) light % 0x10000;
            ly = (float) light / 0x10000;
        }

        OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, lx, ly);
        RenderHelper.disableStandardItemLighting();

        // All of these are done in reverse order, by the way, if you're reviewing this :P

        GlStateManager.translate(x, y, z);
        GlStateManager.translate(0.5, 0.451, 0.5);
        GlStateManager.rotate((float) (90.0 * rotations.indexOf(rotation)), 0, 1, 0);
        GlStateManager.translate(0, 0, -0.468);
        GlStateManager.rotate(180, 1, 0, 0);
        GlStateManager.scale(0.875, 0.875, 0.875);

        GlStateManager.translate(0, 0, 0.01);
        GlStateManager.scale(1, 1, -1);
        renderPage(clipboard.getClipboard());

        OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, lastBrightnessX, lastBrightnessY);
        RenderHelper.enableStandardItemLighting();
        GlStateManager.popMatrix();
    }

    /** Draws the clipboard's current page, centred on the origin in a square one unit wide. */
    @SideOnly(Side.CLIENT)
    private static void renderPage(ItemStack stack) {
        int width = MetaTileEntityClipboard.PAGE_WIDTH;
        int height = MetaTileEntityClipboard.PAGE_HEIGHT;
        float scale = 1f / Math.max(width, height);
        GlStateManager.translate(-scale * width / 2f, -scale * height / 2f, 0);
        GlStateManager.scale(scale, scale, 1);
        GlStateManager.color(1, 1, 1, 1);
        GlStateManager.enableBlend();
        GTGuiTextures.CLIPBOARD_PAPER_BACKGROUND.draw(0, 0, width, height);
        GlStateManager.translate(0, 0, 0.001);
        GlStateManager.depthMask(false);

        FontRenderer font = Minecraft.getMinecraft().fontRenderer;
        GTGuiTextures.CLIPBOARD_TEXT_BOX.draw(18, 8, 130, 14);
        drawText(font, ClipboardBehavior.getTitle(stack), 20, 10);
        for (int line = 0; line < ClipboardBehavior.TASKS; line++) {
            int y = MetaTileEntityClipboard.PAGE_TASK_Y + MetaTileEntityClipboard.PAGE_TASK_SPACING * line;
            int buttonSize = MetaTileEntityClipboard.PAGE_BUTTON_SIZE;
            GTGuiTextures.CLIPBOARD_BUTTON[ClipboardBehavior.getButtonState(stack, line)].draw(
                    MetaTileEntityClipboard.PAGE_BUTTON_X, y, buttonSize, buttonSize);
            GTGuiTextures.CLIPBOARD_TEXT_BOX.draw(22, y + 1, 140, 12);
            drawText(font, ClipboardBehavior.getString(stack, line), 24, y + 3);
        }
        int arrowSize = MetaTileEntityClipboard.PAGE_ARROW_SIZE;
        int arrowY = MetaTileEntityClipboard.PAGE_ARROW_Y;
        GTGuiTextures.BUTTON_LEFT.draw(MetaTileEntityClipboard.PAGE_LEFT_X, arrowY, arrowSize, arrowSize);
        GTGuiTextures.BUTTON_RIGHT.draw(MetaTileEntityClipboard.PAGE_RIGHT_X, arrowY, arrowSize, arrowSize);
        String page = (ClipboardBehavior.getPageNum(stack) + 1) + " / " + ClipboardBehavior.MAX_PAGES;
        drawText(font, page, width / 2 - font.getStringWidth(page) / 2, 208 - font.FONT_HEIGHT / 2);

        GlStateManager.depthMask(true);
        GlStateManager.color(1, 1, 1, 1);
        GlStateManager.disableLighting();
    }

    @SideOnly(Side.CLIENT)
    private static void drawText(FontRenderer font, String text, int x, int y) {
        GlStateManager.disableBlend();
        font.drawString(text, x, y, ClipboardBehavior.TEXT_COLOR);
        GlStateManager.enableBlend();
        GlStateManager.color(1, 1, 1, 1);
    }

    @SideOnly(Side.CLIENT)
    public TextureAtlasSprite getParticleTexture() {
        return textures[0];
    }

    /**
     * The clipboard's boxes, in a class of their own so that a server, which builds the renderer with the machine but
     * never draws it, does not load CodeChickenLib's type.
     */
    @SideOnly(Side.CLIENT)
    private static final class Boxes {

        static final Cuboid6 PAGE =
                new Cuboid6(3 / 16.0, 0.25 / 16.0, 0.25 / 16.0, 13 / 16.0, 14.25 / 16.0, 0.3 / 16.0);
        static final Cuboid6 BOARD =
                new Cuboid6(2.75 / 16.0, 0 / 16.0, 0 / 16.0, 13.25 / 16.0, 15.25 / 16.0, 0.25 / 16.0);
        static final Cuboid6 CLIP =
                new Cuboid6(5.75 / 16.0, 14.75 / 16.0, 0.25 / 16.0, 10.25 / 16.0, 15.5 / 16.0, 0.4 / 16.0);
        static final Cuboid6 GRASP = new Cuboid6(7 / 16.0, 15.25 / 16.0, 0.1 / 16.0, 9 / 16.0, 16 / 16.0, 0.35 / 16.0);
    }
}
