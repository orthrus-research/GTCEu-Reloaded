package gregtech.client.renderer.look;

import dev.orthlib.api.geometry.Affine3;
import dev.orthlib.client.mesh.ItemTransforms;
import gregtech.api.GTValues;
import gregtech.api.GregTechAPI;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.registry.MTERegistry;
import gregtech.api.pipenet.block.material.BlockMaterialPipe;
import gregtech.api.unification.material.Material;
import gregtech.api.unification.material.Materials;
import gregtech.api.util.GTLog;
import gregtech.common.blocks.MetaBlocks;
import gregtech.common.covers.facade.FacadeHelper;
import gregtech.common.items.MetaItems;
import gregtech.common.items.ToolItems;
import gregtech.common.items.behaviors.FacadeItem;
import gregtech.common.metatileentities.MetaTileEntities;
import gregtech.common.pipelike.cable.Insulation;
import gregtech.common.pipelike.fluidpipe.FluidPipeType;
import gregtech.common.pipelike.itempipe.ItemPipeType;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.PrintWriter;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import javax.imageio.ImageIO;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.RenderItem;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldVertexBufferUploader;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.block.model.ItemCameraTransforms;
import net.minecraft.client.renderer.block.model.ItemCameraTransforms.TransformType;
import net.minecraft.client.shader.Framebuffer;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.init.Blocks;
import net.minecraft.init.Enchantments;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.client.ForgeHooksClient;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.ReflectionHelper;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import net.minecraftforge.items.CapabilityItemHandler;
import net.minecraftforge.items.IItemHandler;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

/**
 * The item pose check, a probe for the game tests (on with {@code -Dgregtech.lookParity=true}), with two runs.
 *
 * <p>A chat line with {@code gtitemposes} draws each of a list of stacks as the game draws it, in every pose, into a
 * framebuffer of its own, and writes one PNG for each stack and pose under {@code item-poses} in the game folder, with
 * {@code item-poses.txt}: the pixels drawn, and the matrix the game applies for the pose beside the one OrthLib's
 * standard transforms give. A held or worn pose is seen from a little above and to one side, so that a flat model is
 * never edge on. The enchantment glint moves with the clock, so the report names the stacks whose pictures are to be
 * compared by their covered pixels only.
 *
 * <p>A chat line with {@code gtitemmeasure} opens a screen of 54 machine stacks and, after a warm-up, records for
 * {@link #SAMPLE_SECONDS} seconds the time from frame to frame, the time the stacks took to submit, the draws they
 * made through the game's tessellator and what the client thread allocated, with no frame limit or vertical sync. It
 * writes {@code item-screen.txt}. {@code gtitemmeasure tagged} does the same with the machines painted, each its own
 * colour, and {@code gtitemmeasure live} with 54 of the test addon's stacks whose drawing follows a clock that moves
 * each frame, {@code gtitemmeasure pipes} with 54 pipe items, {@code gtitemmeasure facades} with 54 facades and
 * {@code gtitemmeasure variants} with 54 facades of two tag variants of one block by turns; they write
 * {@code item-screen-tagged.txt}, {@code item-screen-live.txt}, {@code item-screen-pipes.txt},
 * {@code item-screen-facades.txt} and {@code item-screen-variants.txt}.
 */
@SideOnly(Side.CLIENT)
public final class ItemPoseProbe {

    private static final int SIZE = 256;
    static final int CLEAR = 0xFF203040;
    private static final int WARMUP_SECONDS = 15;
    private static final int SAMPLE_SECONDS = 60;
    private static final int PAINT = 0xD02020;

    private static volatile boolean requested;

    private ItemPoseProbe() {}

    /** Listens for the chat lines that run the checks, where the probe is on. */
    public static void register() {
        if (LookParity.ON) {
            MinecraftForge.EVENT_BUS.register(ItemPoseProbe.class);
        }
    }

    @SubscribeEvent
    public static void onChat(ClientChatReceivedEvent event) {
        String text = event.getMessage().getUnformattedText();
        if (text.contains("gtitemposes")) {
            requested = true;
        } else if (text.contains("gtitemmeasure tagged")) {
            measure(Screen.TAGGED);
        } else if (text.contains("gtitemmeasure live")) {
            measure(Screen.LIVE);
        } else if (text.contains("gtitemmeasure facades")) {
            measure(Screen.FACADES);
        } else if (text.contains("gtitemmeasure variants")) {
            measure(Screen.VARIANTS);
        } else if (text.contains("gtitemmeasure pipes")) {
            measure(Screen.PIPES);
        } else if (text.contains("gtitemmeasure")) {
            measure(Screen.PLAIN);
        }
    }

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.END && requested) {
            requested = false;
            run();
        }
    }

    enum Pose {
        SCREEN(TransformType.GUI, false),
        FIRST_LEFT(TransformType.FIRST_PERSON_LEFT_HAND, true),
        FIRST_RIGHT(TransformType.FIRST_PERSON_RIGHT_HAND, false),
        THIRD_LEFT(TransformType.THIRD_PERSON_LEFT_HAND, true),
        THIRD_RIGHT(TransformType.THIRD_PERSON_RIGHT_HAND, false),
        HEAD(TransformType.HEAD, false),
        DROPPED(TransformType.GROUND, false),
        FRAME(TransformType.FIXED, false);

        private final TransformType type;
        private final boolean left;

        Pose(TransformType type, boolean left) {
            this.type = type;
            this.left = left;
        }

        String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * A stack to draw.
     *
     * @param tool       whether its pose is to be compared with the tools' standard, not the blocks'
     * @param silhouette whether only its covered pixels are the same from run to run
     */
    private record Sample(String name, ItemStack stack, boolean tool, boolean silhouette) {

        Sample(String name, ItemStack stack) {
            this(name, stack, false, false);
        }
    }

    /** Draws every stack in every pose and writes the report. Client thread, outside a frame. */
    public static String run() {
        Path game = Minecraft.getMinecraft().gameDir.toPath();
        Path folder = game.resolve("item-poses");
        String line;
        int stacks = 0, shots = 0, empty = 0, failed = 0, differ = 0;
        double largest = 0;
        try (PrintWriter out =
                new PrintWriter(Files.newBufferedWriter(game.resolve("item-poses.txt"), StandardCharsets.UTF_8))) {
            Files.createDirectories(folder);
            for (Sample sample : samples()) {
                stacks++;
                IBakedModel model =
                        Minecraft.getMinecraft().getRenderItem().getItemModelWithOverrides(sample.stack(), null, null);
                out.print(
                        "stack " + sample.name() + " model=" + model.getClass().getSimpleName() + " compare="
                                + (sample.silhouette() ? "silhouette" : "pixels") + "\n");
                for (Pose pose : Pose.values()) {
                    try {
                        int[] pixels = draw(sample.stack(), pose);
                        int drawn = covered(pixels);
                        shots++;
                        if (drawn == 0) empty++;
                        BufferedImage image = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
                        image.setRGB(0, 0, SIZE, SIZE, pixels, 0, SIZE);
                        ImageIO.write(
                                image,
                                "png",
                                folder.resolve(sample.name() + "-" + pose.id() + ".png")
                                        .toFile());
                        out.print("shot " + sample.name() + " " + pose.id() + " pixels=" + drawn + "\n");

                        double[] applied = applied(model, pose);
                        double[] standard = standard(sample.tool(), pose);
                        double delta = 0;
                        for (int i = 0; i < applied.length; i++) {
                            delta = Math.max(delta, Math.abs(applied[i] - standard[i]));
                        }
                        largest = Math.max(largest, delta);
                        if (delta > 1e-5) differ++;
                        out.print(String.format(
                                Locale.ROOT,
                                "matrix %s %s standard=%s delta=%.6f applied=%s orthlib=%s%n",
                                sample.name(),
                                pose.id(),
                                sample.tool() ? "tool" : "block",
                                delta,
                                numbers(applied),
                                numbers(standard)));
                    } catch (RuntimeException e) {
                        failed++;
                        GTLog.logger.error("item poses: {} {}", sample.name(), pose.id(), e);
                        out.print("shot " + sample.name() + " " + pose.id() + " failed: " + e + "\n");
                    }
                }
            }
            line = String.format(
                    Locale.ROOT,
                    "item poses: stacks=%d shots=%d empty=%d failed=%d differ=%d max_delta=%.6f",
                    stacks,
                    shots,
                    empty,
                    failed,
                    differ,
                    largest);
            out.print(line + "\n");
        } catch (IOException | RuntimeException e) {
            GTLog.logger.error("item poses: could not run", e);
            return "item poses: could not run: " + e;
        }
        GTLog.logger.info(line); // after the report is written: the line tells the test the files are there
        return line;
    }

    private static List<Sample> samples() {
        List<Sample> samples = new ArrayList<>();
        samples.add(new Sample("lv_machine", first(MetaTileEntities.MACERATOR).getStackForm()));
        samples.add(new Sample(
                "painted_machine",
                tagged(
                        first(MetaTileEntities.MACERATOR).getStackForm(),
                        MetaTileEntity.TAG_KEY_PAINTING_COLOR,
                        PAINT)));
        samples.add(new Sample("multiblock", MetaTileEntities.MULTI_FURNACE.getStackForm()));
        samples.add(new Sample(
                "generator", first(MetaTileEntities.COMBUSTION_GENERATOR).getStackForm()));
        // these four have animated textures: another run may catch another frame
        samples.add(new Sample("miner", first(MetaTileEntities.MINER).getStackForm(), false, true));
        samples.add(
                new Sample("rotor_holder", first(MetaTileEntities.ROTOR_HOLDER).getStackForm()));
        samples.add(new Sample("crate", MetaTileEntities.WOODEN_CRATE.getStackForm()));
        ItemStack taped = MetaTileEntities.WOODEN_CRATE.getStackForm();
        NBTTagCompound tape = new NBTTagCompound();
        tape.setBoolean("Taped", true);
        taped.setTagCompound(tape);
        samples.add(new Sample("taped_crate", taped));
        samples.add(new Sample("drum", MetaTileEntities.STEEL_DRUM.getStackForm()));
        samples.add(new Sample(
                "quantum_chest", first(MetaTileEntities.QUANTUM_CHEST).getStackForm(), false, true));
        samples.add(
                new Sample("quantum_tank", first(MetaTileEntities.QUANTUM_TANK).getStackForm(), false, true));
        samples.add(new Sample("creative_tank", MetaTileEntities.CREATIVE_TANK.getStackForm(), false, true));
        samples.add(new Sample("clipboard", MetaTileEntities.CLIPBOARD_TILE.getStackForm()));

        String mod = GTValues.MODID;
        samples.add(new Sample(
                "bare_wire", pipe(MetaBlocks.CABLES.get(mod)[Insulation.WIRE_SINGLE.ordinal()], Materials.Copper)));
        samples.add(new Sample(
                "insulated_cable",
                pipe(MetaBlocks.CABLES.get(mod)[Insulation.CABLE_SINGLE.ordinal()], Materials.Copper)));
        samples.add(new Sample(
                "fluid_pipe", pipe(MetaBlocks.FLUID_PIPES.get(mod)[FluidPipeType.NORMAL.ordinal()], Materials.Steel)));
        samples.add(new Sample(
                "wooden_fluid_pipe",
                pipe(MetaBlocks.FLUID_PIPES.get(mod)[FluidPipeType.NORMAL.ordinal()], Materials.Wood)));
        samples.add(new Sample(
                "item_pipe", pipe(MetaBlocks.ITEM_PIPES.get(mod)[ItemPipeType.NORMAL.ordinal()], Materials.Tin)));
        samples.add(new Sample(
                "restrictive_item_pipe",
                pipe(MetaBlocks.ITEM_PIPES.get(mod)[ItemPipeType.RESTRICTIVE_NORMAL.ordinal()], Materials.Tin)));
        samples.add(new Sample("laser_pipe", new ItemStack(MetaBlocks.LASER_PIPES[0])));
        samples.add(new Sample("optical_pipe", new ItemStack(MetaBlocks.OPTICAL_PIPES[0])));

        samples.add(new Sample("facade_stone", facade(new ItemStack(Blocks.STONE))));
        samples.add(new Sample("facade_grass", facade(new ItemStack(Blocks.GRASS))));
        // a facade takes full cubes alone, and no glass is one: this stack holds stone, and ice stands for glass
        samples.add(new Sample("facade_glass", facade(new ItemStack(Blocks.GLASS))));
        samples.add(new Sample("facade_ice", facade(new ItemStack(Blocks.ICE))));

        samples.add(new Sample("toolbelt_empty", ToolItems.TOOLBELT.get(Materials.Iron), true, false));
        samples.add(new Sample("toolbelt_tool", toolbelt(null, false), true, false));
        samples.add(new Sample("toolbelt_enchanted_tool", toolbelt(Enchantments.EFFICIENCY, false), true, true));
        samples.add(new Sample("toolbelt_enchanted_belt", toolbelt(null, true), true, true));
        return samples;
    }

    private static <T> T first(T[] tiers) {
        return Arrays.stream(tiers).filter(Objects::nonNull).findFirst().orElseThrow();
    }

    private static ItemStack tagged(ItemStack stack, String key, int value) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger(key, value);
        stack.setTagCompound(tag);
        return stack;
    }

    private static ItemStack pipe(gregtech.api.pipenet.block.material.BlockMaterialPipe<?, ?> pipe, Material of) {
        if (!pipe.getEnabledMaterials().contains(of)) {
            throw new IllegalStateException(pipe.getRegistryName() + " is not made of " + of.getName());
        }
        return pipe.getItem(of);
    }

    private static ItemStack facade(ItemStack block) {
        ItemStack stack = MetaItems.COVER_FACADE.getStackForm();
        FacadeItem.setFacadeStack(stack, block);
        return stack;
    }

    /** A toolbelt with a wrench selected, the wrench or the belt itself enchanted. */
    static ItemStack toolbelt(Enchantment enchantment, boolean enchantedBelt) {
        ItemStack belt = ToolItems.TOOLBELT.get(Materials.Iron);
        ItemStack tool = ToolItems.WRENCH.get(Materials.Iron);
        if (enchantment != null) tool.addEnchantment(enchantment, 1);
        IItemHandler slots = belt.getCapability(CapabilityItemHandler.ITEM_HANDLER_CAPABILITY, null);
        if (slots == null || !slots.insertItem(0, tool, false).isEmpty()) {
            throw new IllegalStateException("the toolbelt does not take the tool");
        }
        ToolItems.TOOLBELT.setSelectedTool(0, belt);
        if (ToolItems.TOOLBELT.getSelectedTool(belt).isEmpty()) {
            throw new IllegalStateException("the toolbelt selects no tool");
        }
        if (enchantedBelt) belt.addEnchantment(Enchantments.EFFICIENCY, 1);
        return belt;
    }

    /** The stack as the game draws it in one pose, on the clear colour, rows from the top. */
    static int[] draw(ItemStack stack, Pose pose) {
        Minecraft minecraft = Minecraft.getMinecraft();
        RenderItem items = minecraft.getRenderItem();
        Framebuffer fbo = new Framebuffer(SIZE, SIZE, true);
        int[] pixels = new int[SIZE * SIZE];
        try {
            fbo.setFramebufferColor(0x20 / 255f, 0x30 / 255f, 0x40 / 255f, 1);
            fbo.framebufferClear();
            fbo.bindFramebuffer(true);
            GlStateManager.matrixMode(GL11.GL_PROJECTION);
            GlStateManager.pushMatrix();
            GlStateManager.loadIdentity();
            if (pose == Pose.SCREEN) {
                GlStateManager.ortho(0, 16, 16, 0, 1000, 3000);
            } else {
                GlStateManager.ortho(-1, 1, -1, 1, -10, 10);
            }
            GlStateManager.matrixMode(GL11.GL_MODELVIEW);
            GlStateManager.pushMatrix();
            GlStateManager.loadIdentity();
            GlStateManager.enableDepth();
            GlStateManager.depthMask(true);
            GlStateManager.enableAlpha();
            GlStateManager.enableBlend();
            GlStateManager.color(1, 1, 1, 1);
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, 240, 240);
            if (pose == Pose.SCREEN) {
                GlStateManager.translate(0, 0, -2000);
                RenderHelper.enableGUIStandardItemLighting();
                items.renderItemAndEffectIntoGUI(stack, 0, 0);
            } else {
                RenderHelper.enableStandardItemLighting();
                GlStateManager.rotate(20, 1, 0, 0);
                GlStateManager.rotate(30, 0, 1, 0);
                items.renderItem(stack, minecraft.player, pose.type, pose.left);
            }
            RenderHelper.disableStandardItemLighting();
            GlStateManager.matrixMode(GL11.GL_PROJECTION);
            GlStateManager.popMatrix();
            GlStateManager.matrixMode(GL11.GL_MODELVIEW);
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
            minecraft.getFramebuffer().bindFramebuffer(true);
        }
        return pixels;
    }

    static int covered(int[] pixels) {
        int covered = 0;
        for (int pixel : pixels) {
            if (pixel != CLEAR) covered++;
        }
        return covered;
    }

    /** The matrix the game applies for the model's pose, as rows of three by four. */
    private static double[] applied(IBakedModel model, Pose pose) {
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        GlStateManager.pushMatrix();
        GlStateManager.loadIdentity();
        ForgeHooksClient.handleCameraTransforms(model, pose.type, pose.left);
        FloatBuffer columns = BufferUtils.createFloatBuffer(16);
        GL11.glGetFloatv(GL11.GL_MODELVIEW_MATRIX, columns);
        GlStateManager.popMatrix();
        double[] rows = new double[12];
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 4; column++) {
                rows[row * 4 + column] = columns.get(column * 4 + row);
            }
        }
        return rows;
    }

    private static double[] standard(boolean tool, Pose pose) {
        ItemTransforms transforms = ItemTransforms.current();
        ItemCameraTransforms standard = tool ? transforms.tool() : transforms.block();
        Affine3 affine = transforms.affine(standard, pose.type);
        return affine.coefficients();
    }

    private static String numbers(double[] matrix) {
        StringBuilder text = new StringBuilder("[");
        for (int i = 0; i < matrix.length; i++) {
            if (i > 0) text.append(',');
            // rounded first, so a negative zero and a zero read alike
            text.append(Math.round(matrix[i] * 1e6) / 1e6 + 0.0);
        }
        return text.append(']').toString();
    }

    /** The screens that are measured. */
    private enum Screen {
        PLAIN("item screen", "item-screen.txt"),
        TAGGED("item screen tagged", "item-screen-tagged.txt"),
        LIVE("item screen live", "item-screen-live.txt"),
        PIPES("item screen pipes", "item-screen-pipes.txt"),
        FACADES("item screen facades", "item-screen-facades.txt"),
        VARIANTS("item screen variants", "item-screen-variants.txt");

        private final String title;
        private final String file;

        Screen(String title, String file) {
            this.title = title;
            this.file = file;
        }
    }

    /** Opens a screen of stacks, which measures itself and closes. */
    private static void measure(Screen screen) {
        List<ItemStack> stacks = new ArrayList<>();
        Runnable frame = () -> {};
        if (screen == Screen.LIVE) {
            List<ItemStack> live = ItemFixtureProbe.liveStacks();
            for (int i = 0; i < 54; i++) {
                stacks.add(live.get(i % live.size()).copy());
            }
            long[] ticks = new long[1];
            frame = () -> ItemFixtureProbe.setClock(ticks[0]++);
        } else if (screen == Screen.FACADES) {
            // this mod's and the game's blocks alone, so that the screen is the same whatever addons are beside it
            List<ItemStack> blocks = FacadeHelper.getValidFacadeItems().stream()
                    .filter(block -> {
                        String mod = block.getItem().getRegistryName().getNamespace();
                        return mod.equals("minecraft") || mod.equals(GTValues.MODID);
                    })
                    .toList();
            for (int i = 0; i < 54; i++) {
                stacks.add(facade(blocks.get(i * blocks.size() / 54)));
            }
        } else if (screen == Screen.VARIANTS) {
            // two facades that differ by their tag alone, by turns
            for (int i = 0; i < 54; i++) {
                stacks.add(ItemFixtureProbe.variantFacade(i % 2));
            }
        } else if (screen == Screen.PIPES) {
            List<ItemStack> pipes = pipeStacks();
            // spread over the kinds and materials
            for (int i = 0; i < 54; i++) {
                stacks.add(pipes.get(i * pipes.size() / 54));
            }
        } else {
            List<MetaTileEntity> machines = new ArrayList<>();
            for (MTERegistry registry : GregTechAPI.mteManager.getRegistries()) {
                registry.forEach(machine -> {
                    // this mod's alone, so that the screen is the same whatever addons are beside it
                    if (machine.metaTileEntityId.getNamespace().equals(GTValues.MODID)) machines.add(machine);
                });
            }
            machines.sort(Comparator.comparing((MetaTileEntity machine) -> machine.metaTileEntityId.toString()));
            // every so many ids apart, so that the screen holds many kinds of machine
            for (int i = 0; i < 54; i++) {
                ItemStack stack = machines.get(i * machines.size() / 54).getStackForm();
                if (screen == Screen.TAGGED) {
                    int colour = java.awt.Color.HSBtoRGB(i / 54f, 0.8f, 0.9f) & 0xFFFFFF;
                    tagged(stack, MetaTileEntity.TAG_KEY_PAINTING_COLOR, colour);
                }
                stacks.add(stack);
            }
        }
        Minecraft.getMinecraft().displayGuiScreen(new MachineScreen(screen, stacks, frame));
    }

    /** This mod's pipe items, so that the screen is the same whatever addons are beside it. */
    private static List<ItemStack> pipeStacks() {
        List<BlockMaterialPipe<?, ?>> pipes = new ArrayList<>();
        pipes.addAll(Arrays.asList(MetaBlocks.CABLES.get(GTValues.MODID)));
        pipes.addAll(Arrays.asList(MetaBlocks.FLUID_PIPES.get(GTValues.MODID)));
        pipes.addAll(Arrays.asList(MetaBlocks.ITEM_PIPES.get(GTValues.MODID)));
        List<ItemStack> stacks = new ArrayList<>();
        for (BlockMaterialPipe<?, ?> pipe : pipes) {
            pipe.getEnabledMaterials().stream().sorted().forEach(material -> stacks.add(pipe.getItem(material)));
        }
        for (Block pipe : MetaBlocks.LASER_PIPES) stacks.add(new ItemStack(pipe));
        for (Block pipe : MetaBlocks.OPTICAL_PIPES) stacks.add(new ItemStack(pipe));
        return stacks;
    }

    /** Puts an uploader into the game's tessellator, giving back the one it held. */
    static Object swap(Object uploader) {
        Field field = ReflectionHelper.findField(Tessellator.class, "vboUploader", "field_178182_b");
        try {
            Object held = field.get(Tessellator.getInstance());
            field.set(Tessellator.getInstance(), uploader);
            return held;
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    private static final class CountingUploader extends WorldVertexBufferUploader {

        private int draws;

        @Override
        public void draw(BufferBuilder buffer) {
            draws++;
            super.draw(buffer);
        }
    }

    private static final class MachineScreen extends GuiScreen {

        private final Screen screen;
        private final List<ItemStack> stacks;
        private final Runnable beforeFrame;
        private final com.sun.management.ThreadMXBean threads =
                (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        private final List<Long> frameBytes = new ArrayList<>();
        private final List<Long> submitBytes = new ArrayList<>();
        private final List<Long> drawBytes = new ArrayList<>();
        private long lastAllocated;
        private final List<Long> frames = new ArrayList<>();
        private final List<Long> submits = new ArrayList<>();
        private final CountingUploader counter = new CountingUploader();
        private int limit;
        private boolean vsync;
        private long opened;
        private long built, drawnAfresh;
        private long last;
        private int fewest = Integer.MAX_VALUE;
        private int most;
        private Object uploader;

        MachineScreen(Screen screen, List<ItemStack> stacks, Runnable beforeFrame) {
            this.screen = screen;
            this.stacks = stacks;
            this.beforeFrame = beforeFrame;
        }

        @Override
        public void initGui() {
            if (uploader != null) return;
            limit = mc.gameSettings.limitFramerate;
            vsync = mc.gameSettings.enableVsync;
            mc.gameSettings.limitFramerate = 260; // the game's "unlimited"
            mc.gameSettings.enableVsync = false;
            org.lwjgl.opengl.Display.setVSyncEnabled(false);
            uploader = swap(counter);
            opened = System.nanoTime();
        }

        @Override
        public boolean doesGuiPauseGame() {
            return false;
        }

        @Override
        public void drawScreen(int mouseX, int mouseY, float partialTicks) {
            long now = System.nanoTime();
            long allocated =
                    threads.getThreadAllocatedBytes(Thread.currentThread().threadId());
            beforeFrame.run();
            drawRect(0, 0, width, height, CLEAR);
            int before = counter.draws;
            long allocatedBefore =
                    threads.getThreadAllocatedBytes(Thread.currentThread().threadId());
            long start = System.nanoTime();
            RenderHelper.enableGUIStandardItemLighting();
            for (int i = 0; i < stacks.size(); i++) {
                itemRender.renderItemAndEffectIntoGUI(stacks.get(i), 8 + i % 9 * 18, 8 + i / 9 * 18);
            }
            RenderHelper.disableStandardItemLighting();
            long submitted = System.nanoTime() - start;
            long drawing =
                    threads.getThreadAllocatedBytes(Thread.currentThread().threadId()) - allocatedBefore;
            int draws = counter.draws - before;
            if (now - opened >= WARMUP_SECONDS * 1_000_000_000L) {
                if (last != 0) {
                    frames.add(now - last);
                    submits.add(submitted);
                    // from this frame's drawing to the last one's: all the client thread made between them
                    frameBytes.add(allocated - lastAllocated);
                    submitBytes.add(drawing);
                    if (draws > 0) drawBytes.add(drawing / draws);
                    fewest = Math.min(fewest, draws);
                    most = Math.max(most, draws);
                }
                if (last == 0) {
                    built = built();
                    drawnAfresh = MachineItemModel.drawnAfresh;
                }
                last = now;
                lastAllocated = allocated;
                if (now - opened >= (WARMUP_SECONDS + SAMPLE_SECONDS) * 1_000_000_000L) {
                    mc.displayGuiScreen(null);
                    report();
                }
            }
        }

        @Override
        public void onGuiClosed() {
            swap(uploader);
            mc.gameSettings.limitFramerate = limit;
            mc.gameSettings.enableVsync = vsync;
            org.lwjgl.opengl.Display.setVSyncEnabled(vsync);
        }

        private void report() {
            String line = String.format(
                    Locale.ROOT,
                    "%s: stacks=%d frames=%d draws_min=%d draws_max=%d frame_ms_median=%.3f"
                            + " frame_ms_mean=%.3f frame_ms_p95=%.3f submit_ms_median=%.3f submit_ms_p95=%.3f"
                            + " frame_alloc_bytes_median=%d submit_alloc_bytes_median=%d draw_alloc_bytes_median=%d",
                    screen.title,
                    stacks.size(),
                    frames.size(),
                    fewest,
                    most,
                    at(frames, 0.5),
                    frames.stream().mapToLong(Long::longValue).average().orElse(0) / 1e6,
                    at(frames, 0.95),
                    at(submits, 0.5),
                    at(submits, 0.95),
                    median(frameBytes),
                    median(submitBytes),
                    median(drawBytes));
            try {
                Files.write(mc.gameDir.toPath().resolve(screen.file), (line + "\n").getBytes(StandardCharsets.UTF_8));
            } catch (IOException e) {
                GTLog.logger.error("item screen: could not write the report", e);
            }
            // before the screen's line, which tells the test the measurement is over
            GTLog.logger.info(
                    "{} models: built={} drawn_afresh={} kept={}",
                    screen.title,
                    built() - built,
                    MachineItemModel.drawnAfresh - drawnAfresh,
                    LookCatalog.baked().items().size());
            GTLog.logger.info(line);
        }

        /** The item models made to be kept since the game began. */
        private static long built() {
            return MachineItemModel.built + PipeItemModel.built + FacadeItemModel.built;
        }

        private static long median(List<Long> values) {
            long[] sorted = values.stream().mapToLong(Long::longValue).sorted().toArray();
            return sorted.length == 0 ? 0 : sorted[sorted.length / 2];
        }

        private static double at(List<Long> nanos, double share) {
            long[] sorted = nanos.stream().mapToLong(Long::longValue).sorted().toArray();
            return sorted.length == 0 ? 0 : sorted[(int) Math.min(sorted.length - 1, sorted.length * share)] / 1e6;
        }
    }
}
