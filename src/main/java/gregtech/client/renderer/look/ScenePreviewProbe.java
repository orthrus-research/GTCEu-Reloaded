package gregtech.client.renderer.look;

import gregtech.api.GregTechAPI;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntityHolder;
import gregtech.api.metatileentity.registry.MTERegistry;
import gregtech.api.util.BlockInfo;
import gregtech.api.util.GTLog;
import gregtech.client.renderer.scene.WorldSceneRenderer;
import gregtech.client.utils.TrackedDummyWorld;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import javax.imageio.ImageIO;
import javax.vecmath.Vector3f;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.shader.Framebuffer;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

/**
 * The scene preview check, a probe for the game tests (on with {@code -Dgregtech.lookParity=true}, run at the end of
 * the frame after a chat line with {@code gtscenepreview} reaches the client): machines placed in a detached preview
 * world, as the multiblock pages and in-game guides place them, each drawn alone through the scene renderer into a
 * framebuffer of its own. No renderer meshes such a scene, so it is drawn with no provider. For each machine it counts
 * the pixels drawn, the pixels of the missing texture's magenta, and the brightness of the drawn pixels, and checks
 * that the game takes the machine model for it. It writes {@code scene-preview.txt} and {@code scene-preview.png} in
 * the game folder and a line to the log.
 */
@SideOnly(Side.CLIENT)
public final class ScenePreviewProbe {

    /** The machines drawn, by id: an emissive top, a plain hull, a working machine's front. */
    private static final List<String> MACHINES =
            List.of("gregtech:creative_chest", "gregtech:hull.lv", "gregtech:electrolyzer.lv");

    private static final int SIZE = 256;
    private static final int CLEAR = 0xFF203040;

    private static volatile boolean requested;

    private ScenePreviewProbe() {}

    /** Listens for the chat line that runs the check, where the probe is on. */
    public static void register() {
        if (LookParity.ON) {
            MinecraftForge.EVENT_BUS.register(ScenePreviewProbe.class);
        }
    }

    @SubscribeEvent
    public static void onChat(ClientChatReceivedEvent event) {
        if (event.getMessage().getUnformattedText().contains("gtscenepreview")) {
            requested = true;
        }
    }

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.END && requested) {
            requested = false;
            run();
        }
    }

    /** Draws each machine in a preview scene of its own and writes the report. Client thread, outside a frame. */
    public static String run() {
        Path folder = Minecraft.getMinecraft().gameDir.toPath();
        BufferedImage sheet = new BufferedImage(SIZE * MACHINES.size(), SIZE, BufferedImage.TYPE_INT_ARGB);
        int drawn = 0, missing = 0, unmodelled = 0, empty = 0;
        StringBuilder each = new StringBuilder();
        String line;
        try (PrintWriter out =
                new PrintWriter(Files.newBufferedWriter(folder.resolve("scene-preview.txt"), StandardCharsets.UTF_8))) {
            for (int i = 0; i < MACHINES.size(); i++) {
                String id = MACHINES.get(i);
                MetaTileEntity sample = find(id);
                if (sample == null) {
                    out.println(id + ": not registered");
                    empty++;
                    continue;
                }
                Shot shot = draw(sample);
                sheet.setRGB(i * SIZE, 0, SIZE, SIZE, shot.pixels, 0, SIZE);
                drawn++;
                if (shot.drawn == 0) empty++;
                if (shot.magenta > 0) missing++;
                if (!shot.modelled) unmodelled++;
                String shown = id + " pixels=" + shot.drawn + " magenta=" + shot.magenta + " p95=" + shot.p95
                        + " model=" + shot.model;
                out.println(shown);
                each.append("; ").append(shown);
            }
            ImageIO.write(sheet, "png", folder.resolve("scene-preview.png").toFile());
            line = "scene preview: machines=" + drawn + " empty=" + empty + " missing=" + missing + " unmodelled="
                    + unmodelled + each;
            out.println(line);
        } catch (IOException | RuntimeException e) {
            GTLog.logger.error("scene preview: could not run", e);
            return "scene preview: could not run: " + e;
        }
        GTLog.logger.info(line); // after the report is written: the line tells the test the files are there
        return line;
    }

    private static MetaTileEntity find(String id) {
        ResourceLocation name = new ResourceLocation(id);
        for (MTERegistry registry : GregTechAPI.mteManager.getRegistries()) {
            MetaTileEntity machine = registry.getObject(name);
            if (machine != null) return machine;
        }
        return null;
    }

    private record Shot(int[] pixels, int drawn, int magenta, int p95, boolean modelled, String model) {}

    /**
     * One machine at the origin of a preview world of its own, in its default facing (north; a machine with no world
     * cannot be turned, since some update their neighbours as they turn), seen from the north-west above.
     */
    private static Shot draw(MetaTileEntity sample) {
        TrackedDummyWorld world = new TrackedDummyWorld();
        MetaTileEntityHolder holder = new MetaTileEntityHolder();
        MetaTileEntity machine = holder.setMetaTileEntity(sample);
        machine.onPlacement();
        BlockPos pos = BlockPos.ORIGIN;
        world.addBlock(pos, new BlockInfo(sample.getBlock().getDefaultState(), holder));
        IBlockState actual = world.getBlockState(pos).getActualState(world, pos);
        Object model = Minecraft.getMinecraft().getBlockRendererDispatcher().getModelForState(actual);

        WorldSceneRenderer scene = new WorldSceneRenderer(world) {};
        scene.setClearColor(CLEAR);
        scene.addRenderedBlocks(Set.of(pos));
        scene.setCameraLookAt(new Vector3f(-1.2f, 2.0f, -1.6f), new Vector3f(0.5f, 0.5f, 0.5f), new Vector3f(0, 1, 0));

        Framebuffer fbo = new Framebuffer(SIZE, SIZE, true);
        int[] pixels = new int[SIZE * SIZE];
        try {
            fbo.setFramebufferColor(0, 0, 0, 0);
            fbo.framebufferClear();
            fbo.bindFramebuffer(true);
            GlStateManager.pushMatrix();
            scene.render(0, 0, SIZE, SIZE, -1, -1);
            GlStateManager.popMatrix();
            ByteBuffer read = BufferUtils.createByteBuffer(SIZE * SIZE * 4);
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
            GL11.glReadPixels(0, 0, SIZE, SIZE, GL12.GL_BGRA, GL11.GL_UNSIGNED_BYTE, read);
            for (int y = 0; y < SIZE; y++) {
                for (int x = 0; x < SIZE; x++) {
                    int at = (y * SIZE + x) * 4;
                    int b = read.get(at) & 0xFF, g = read.get(at + 1) & 0xFF, r = read.get(at + 2) & 0xFF;
                    pixels[(SIZE - 1 - y) * SIZE + x] = 0xFF000000 | r << 16 | g << 8 | b;
                }
            }
        } finally {
            fbo.unbindFramebuffer();
            fbo.deleteFramebuffer();
            Minecraft.getMinecraft().getFramebuffer().bindFramebuffer(true);
        }

        int drawn = 0, magenta = 0;
        int[] luma = new int[pixels.length];
        int clear = CLEAR & 0xFFFFFF;
        for (int pixel : pixels) {
            int rgb = pixel & 0xFFFFFF;
            if (Math.abs((rgb >> 16) - (clear >> 16))
                            + Math.abs((rgb >> 8 & 0xFF) - (clear >> 8 & 0xFF))
                            + Math.abs((rgb & 0xFF) - (clear & 0xFF))
                    <= 6) continue;
            int r = rgb >> 16, g = rgb >> 8 & 0xFF, b = rgb & 0xFF;
            if (r > 200 && g < 40 && b > 200) magenta++;
            luma[drawn++] = (r * 299 + g * 587 + b * 114) / 1000;
        }
        int[] seen = Arrays.copyOf(luma, drawn);
        Arrays.sort(seen);
        int p95 = drawn == 0 ? 0 : seen[Math.min(drawn - 1, (int) (drawn * 0.95))];
        return new Shot(
                pixels,
                drawn,
                magenta,
                p95,
                model == MachineModel.INSTANCE,
                model.getClass().getSimpleName());
    }
}
