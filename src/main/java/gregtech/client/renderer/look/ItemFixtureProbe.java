package gregtech.client.renderer.look;

import gregtech.api.GregTechAPI;
import gregtech.api.block.machines.BlockMachine;
import gregtech.api.look.MachineLook;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntityHolder;
import gregtech.api.metatileentity.registry.MTERegistry;
import gregtech.api.pipenet.block.material.BlockMaterialPipe;
import gregtech.api.unification.material.Materials;
import gregtech.api.util.GTLog;
import gregtech.api.util.GTUtility;
import gregtech.common.blocks.MetaBlocks;
import gregtech.common.items.MetaItems;
import gregtech.common.items.behaviors.FacadeItem;
import gregtech.common.metatileentities.MetaTileEntities;
import gregtech.common.pipelike.fluidpipe.FluidPipeType;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintWriter;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import javax.imageio.ImageIO;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderItem;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.init.Blocks;
import net.minecraft.init.Enchantments;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Timer;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.client.ForgeHooksClient;
import net.minecraftforge.client.MinecraftForgeClient;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.property.IExtendedBlockState;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.ReflectionHelper;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.lwjgl.opengl.GL11;

/**
 * Records how the test addon's machines and pipes are drawn as items, with enchanted stacks and toolbelts, and facades
 * of the addon's blocks that differ by their tag or colour or whose model throws. A probe for the game tests (on with {@code -Dgregtech.lookParity=true}), which
 * needs the test addon's jar (mod id {@code gtaddon}) beside this mod.
 *
 * <p>A chat line with {@code gtitemfixtures} draws each as the game draws it in a screen, catching every buffer the
 * drawing hands to the game's tessellator, and writes {@code item-fixtures.txt}, {@code item-fixtures-vertices.bin}
 * and a picture of each under {@code item-fixtures}. A fixture whose drawing follows a clock is drawn at two moments of
 * the clock and two partial ticks.
 *
 * <p>A chat line with {@code gtitemthrow} draws the fixture that throws while drawing and writes to
 * {@code item-throw.txt} what that leaves behind, then mends it. It is run last: what it records is damage.
 */
@SideOnly(Side.CLIENT)
public final class ItemFixtureProbe {

    private static final String ADDON = "gtaddon";
    static final String THROWING = ADDON + ":throwing";
    private static final int[] CLOCKS = {0, 10};
    private static final float[] PARTIALS = {0.25f, 0.75f};
    private static final int THROWS = 100;
    private static final float POSITION_TOLERANCE = 1e-6f;

    private static volatile boolean fixtures;
    private static volatile boolean throwing;

    private ItemFixtureProbe() {}

    /** Listens for the chat lines that run the checks, where the probe is on. */
    public static void register() {
        if (LookParity.ON) {
            MinecraftForge.EVENT_BUS.register(ItemFixtureProbe.class);
        }
    }

    @SubscribeEvent
    public static void onChat(ClientChatReceivedEvent event) {
        String text = event.getMessage().getUnformattedText();
        if (text.contains("gtitemfixtures")) {
            fixtures = true;
        } else if (text.contains("gtitemthrow")) {
            throwing = true;
        }
    }

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (fixtures) {
            fixtures = false;
            record();
        } else if (throwing) {
            throwing = false;
            recordThrow();
        }
    }

    /** The addon stacks whose drawing follows the clock, for the live screen. */
    static List<ItemStack> liveStacks() {
        return List.of(machine("animated"), machine("clock_look"), pipe("time_pipe"));
    }

    static void setClock(long ticks) {
        try {
            Class.forName("com.example.gtaddon.FixtureClock").getField("ticks").setLong(null, ticks);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("the test addon has no clock", e);
        }
    }

    private static int thrown() {
        try {
            return Class.forName("com.example.gtaddon.FixtureClock")
                    .getField("thrown")
                    .getInt(null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("the test addon counts no throws", e);
        }
    }

    private static MetaTileEntity registered(String id) {
        for (MTERegistry registry : GregTechAPI.mteManager.getRegistries()) {
            for (MetaTileEntity machine : registry) {
                if (machine.metaTileEntityId.toString().equals(id)) return machine;
            }
        }
        throw new IllegalStateException("no machine " + id);
    }

    private static ItemStack machine(String name) {
        return registered(ADDON + ":" + name).getStackForm();
    }

    private static Block block(String name) {
        Block block = Block.REGISTRY.getObject(new ResourceLocation(ADDON, name));
        if (!name.equals(Objects.requireNonNull(block.getRegistryName()).getPath())) {
            throw new IllegalStateException("no block " + ADDON + ":" + name);
        }
        return block;
    }

    private static ItemStack pipe(String name) {
        BlockMaterialPipe<?, ?> pipe = (BlockMaterialPipe<?, ?>) block(name);
        return pipe.getItem(pipe.getEnabledMaterials().iterator().next());
    }

    private static ItemStack coloured(ItemStack stack, int colour) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("colour", colour);
        stack.setTagCompound(tag);
        return stack;
    }

    private static ItemStack facade(int colour) {
        return facadeOf(coloured(new ItemStack(block("tinted")), colour));
    }

    /** A facade of the block whose item model is another for variant 1. */
    static ItemStack variantFacade(int variant) {
        ItemStack block = new ItemStack(block("variant_block"));
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("variant", variant);
        block.setTagCompound(tag);
        return facadeOf(block);
    }

    private static void resolve(ItemStack stack) {
        Minecraft.getMinecraft()
                .getRenderItem()
                .getItemModelWithOverrides(stack, null, null)
                .getQuads(null, null, 0);
    }

    /** More facades of one block, in more colours, than plates are kept, then a resource reload. */
    private static void facadeCache(PrintWriter out, ItemStack live) {
        FacadeItemModel.INSTANCE.forget();
        for (int i = 0; i < 300; i++) {
            setColour(i);
            resolve(live);
            resolve(live);
        }
        setColour(0xFFFFFF);
        out.print("facade cache colours=300 size=" + FacadeItemModel.INSTANCE.size() + "\n");
        Minecraft.getMinecraft().refreshResources();
        out.print("facade cache reloaded size=" + FacadeItemModel.INSTANCE.size() + "\n");
    }

    private static ItemStack facadeOf(ItemStack block) {
        ItemStack stack = MetaItems.COVER_FACADE.getStackForm();
        FacadeItem.setFacadeStack(stack, block);
        ItemStack held = FacadeItem.getFacadeStack(stack);
        if (held.getItem() != block.getItem() || !Objects.equals(held.getTagCompound(), block.getTagCompound())) {
            throw new IllegalStateException("the facade does not take " + block + ": " + held);
        }
        return stack;
    }

    private static void setColour(int colour) {
        try {
            Class.forName("com.example.gtaddon.FixtureClock").getField("colour").setInt(null, colour);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("the test addon has no colour", e);
        }
    }

    /** The report being written. */
    private static final class Report {

        private final PrintWriter out;
        private final ItemVertices vertices;
        private final Path pictures;
        private int entries, empty, failed;

        Report(PrintWriter out, ItemVertices vertices, Path pictures) {
            this.out = out;
            this.vertices = vertices;
            this.pictures = pictures;
        }

        /** Draws a stack as a screen does and records it. A glint moves with the clock: its mask alone is kept. */
        void stack(String name, ItemStack stack, boolean glint) {
            stack(name, stack, glint, ItemPoseProbe.Pose.SCREEN);
        }

        /** The same in another pose than a screen's. */
        void stack(String name, ItemStack stack, boolean glint, ItemPoseProbe.Pose pose) {
            entries++;
            try {
                int[][] drawn = new int[1][];
                List<ItemVertices.Drawn> buffers =
                        ItemVertices.captured(() -> drawn[0] = ItemPoseProbe.draw(stack, pose));
                int[] pixels = drawn[0];
                BufferedImage image = new BufferedImage(256, 256, BufferedImage.TYPE_INT_ARGB);
                image.setRGB(0, 0, 256, 256, pixels, 0, 256);
                ImageIO.write(image, "png", pictures.resolve(name + ".png").toFile());
                ByteBuffer picture = ByteBuffer.allocate(pixels.length * 4);
                for (int pixel : pixels) {
                    picture.putInt(glint ? (pixel == ItemPoseProbe.CLEAR ? 0 : 1) : pixel);
                }
                MetaTileEntity drawnFrom = GTUtility.getMetaTileEntity(stack);
                // a machine drawn from a mesh is marked in the vertex file, so that comparisons of runs leave it out
                line(
                        name,
                        drawnFrom != null && MeshLook.isMeshed(drawnFrom) ? " (mesh)" : "",
                        buffers,
                        (glint ? " mask=" : " picture=") + ItemParity.digest(picture.array()) + " pixels="
                                + ItemPoseProbe.covered(pixels));
                if (ItemPoseProbe.covered(pixels) == 0) empty++;
            } catch (IOException | RuntimeException e) {
                fail(name, e);
            }
        }

        void line(String name, String meshed, List<ItemVertices.Drawn> buffers, String rest) throws IOException {
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            int quads = 0;
            for (int i = 0; i < buffers.size(); i++) {
                ItemVertices.Drawn buffer = buffers.get(i);
                vertices.add(name + " #" + i + meshed, buffer.format(), buffer.vertices(), false);
                quads += buffer.vertices().length / buffer.format().getSize() / 4;
                all.write(buffer.vertices());
            }
            if (quads == 0) empty++;
            out.print("fixture " + name + " draws=" + buffers.size() + " quads=" + quads + " sha="
                    + ItemParity.digest(all.toByteArray()) + rest + "\n");
        }

        /**
         * The quads a stack's drawing has and another's has not, and how many of them face up: for a machine that adds
         * a face on top of what the machine it extends draws.
         */
        void ownFace(String name, ItemStack stack, ItemStack parent) {
            try {
                List<byte[]> own = quads(stack);
                for (byte[] quad : quads(parent)) {
                    for (int i = 0; i < own.size(); i++) {
                        if (sameQuad(own.get(i), quad)) {
                            own.remove(i);
                            break;
                        }
                    }
                }
                // the normal of an ITEM vertex is at byte 24: straight up is 0, 127, 0
                long up = own.stream()
                        .filter(quad -> quad[24] == 0 && quad[25] == 127 && quad[26] == 0)
                        .count();
                out.print("face " + name + " own=" + own.size() + " up=" + up + "\n");
            } catch (RuntimeException e) {
                fail(name, e);
            }
        }

        /** How many quads a stack's drawing has, beside those of the missing model. */
        void ofMissing(String name, ItemStack stack) {
            try {
                out.print("missing " + name + " quads=" + quads(stack).size() + " of="
                        + missingQuads(Minecraft.getMinecraft().getRenderItem()) + "\n");
            } catch (RuntimeException e) {
                fail(name, e);
            }
        }

        /** The quads of a stack's drawing, each its bytes. */
        private static List<byte[]> quads(ItemStack stack) {
            List<byte[]> quads = new ArrayList<>();
            for (ItemVertices.Drawn buffer :
                    ItemVertices.captured(() -> ItemPoseProbe.draw(stack, ItemPoseProbe.Pose.SCREEN))) {
                if (!DefaultVertexFormats.ITEM.equals(buffer.format())) {
                    throw new IllegalStateException("not in the ITEM format: " + buffer.format());
                }
                int quad = 4 * buffer.format().getSize();
                for (int at = 0; at < buffer.vertices().length; at += quad) {
                    quads.add(Arrays.copyOfRange(buffer.vertices(), at, at + quad));
                }
            }
            return quads;
        }

        /**
         * Whether two ITEM quads are the same one. A described drawing and a captured one round a position differently,
         * so positions may be {@value ItemFixtureProbe#POSITION_TOLERANCE} apart; every other byte is the same.
         */
        private static boolean sameQuad(byte[] one, byte[] two) {
            if (one.length != two.length) return false;
            ByteBuffer first = ByteBuffer.wrap(one).order(ByteOrder.nativeOrder());
            ByteBuffer second = ByteBuffer.wrap(two).order(ByteOrder.nativeOrder());
            int size = DefaultVertexFormats.ITEM.getSize();
            for (int vertex = 0; vertex < one.length; vertex += size) {
                for (int at = vertex; at < vertex + 12; at += 4) {
                    if (!(Math.abs(first.getFloat(at) - second.getFloat(at)) <= POSITION_TOLERANCE)) return false;
                }
                if (!Arrays.equals(one, vertex + 12, vertex + size, two, vertex + 12, vertex + size)) return false;
            }
            return true;
        }

        void fail(String name, Exception e) {
            failed++;
            GTLog.logger.error("item fixtures: {}", name, e);
            out.print("fixture " + name + " failed: " + e + "\n");
        }
    }

    /** Draws every fixture and writes the report. Client thread, outside a frame. */
    private static void record() {
        Minecraft minecraft = Minecraft.getMinecraft();
        Path game = minecraft.gameDir.toPath();
        Path pictures = game.resolve("item-fixtures");
        try (PrintWriter out = new PrintWriter(
                        Files.newBufferedWriter(game.resolve("item-fixtures.txt"), StandardCharsets.UTF_8));
                ItemVertices vertices = new ItemVertices(game.resolve("item-fixtures-vertices.bin"))) {
            Files.createDirectories(pictures);
            Report report = new Report(out, vertices, pictures);
            Field timerField = ReflectionHelper.findField(Minecraft.class, "timer", "field_71428_T");
            Field partial = ReflectionHelper.findField(Timer.class, "renderPartialTicks", "field_194147_b");
            Object timer = timerField.get(minecraft);
            float was = partial.getFloat(timer);
            try {
                for (int clock : CLOCKS) {
                    for (float part : PARTIALS) {
                        setClock(clock);
                        partial.setFloat(timer, part);
                        String at = "-clock" + clock + "-partial" + (int) (part * 100);
                        report.stack("animated" + at, machine("animated"), false);
                        report.stack("time_pipe" + at, pipe("time_pipe"), false);
                        if (part == PARTIALS[0]) {
                            report.stack(
                                    "animated" + at + "-hand",
                                    machine("animated"),
                                    false,
                                    ItemPoseProbe.Pose.FIRST_RIGHT);
                            report.stack(
                                    "animated" + at + "-dropped",
                                    machine("animated"),
                                    false,
                                    ItemPoseProbe.Pose.DROPPED);
                        }
                    }
                    // the moment the item was drawn at while a drawing was handed no partial tick
                    setClock(clock);
                    partial.setFloat(timer, 0);
                    report.stack("animated-clock" + clock + "-partial0", machine("animated"), false);
                }
            } finally {
                partial.setFloat(timer, was);
            }
            for (int clock : new int[] {0, 20}) {
                setClock(clock);
                report.stack("clock_look-clock" + clock, machine("clock_look"), false);
            }
            setClock(0);
            for (int count = 1; count <= 2; count++) {
                ItemStack stack = machine("count");
                stack.setCount(count);
                report.stack("count-" + count, stack, false);
            }
            report.stack("tag_pipe-red", coloured(pipe("tag_pipe"), 0xE04040), false);
            report.stack("tag_pipe-green", coloured(pipe("tag_pipe"), 0x40E040), false);
            report.stack("helper-item", machine("helper_generator"), false);
            report.ownFace(
                    "helper-own-face",
                    machine("helper_generator"),
                    MetaTileEntities.COMBUSTION_GENERATOR[0].getStackForm());
            placed(report, "helper-placed", inWorld(registered(ADDON + ":helper_generator")));

            ItemStack machine = Arrays.stream(MetaTileEntities.MACERATOR)
                    .filter(Objects::nonNull)
                    .findFirst()
                    .orElseThrow()
                    .getStackForm();
            report.stack("plain_machine", machine.copy(), true);
            machine.addEnchantment(Enchantments.EFFICIENCY, 1);
            report.stack("enchanted_machine", machine, true);
            ItemStack enchantedPipe =
                    MetaBlocks.FLUID_PIPES.get(gregtech.api.GTValues.MODID)[FluidPipeType.NORMAL.ordinal()].getItem(
                            Materials.Steel);
            report.stack("plain_pipe", enchantedPipe.copy(), true);
            enchantedPipe.addEnchantment(Enchantments.EFFICIENCY, 1);
            report.stack("enchanted_pipe", enchantedPipe, true);

            report.stack("undescribed_pipe", pipe("undescribed_pipe"), false);
            report.stack("beam_pipe", new ItemStack(block("beam_pipe")), false);
            report.stack("broken_pipe", new ItemStack(block("broken_pipe")), false);
            report.ofMissing("broken_pipe", new ItemStack(block("broken_pipe")));

            // each pair is drawn in both orders, so that nothing kept for the first can show in the second
            FacadeItemModel.INSTANCE.forget();
            report.stack("facade-red-first", facade(0xE04040), false);
            report.stack("facade-blue-after-red", facade(0x4040E0), false);
            FacadeItemModel.INSTANCE.forget();
            report.stack("facade-blue-first", facade(0x4040E0), false);
            report.stack("facade-red-after-blue", facade(0xE04040), false);
            FacadeItemModel.INSTANCE.forget();
            report.stack("facade-model-a-first", variantFacade(0), false);
            report.stack("facade-model-b-after-a", variantFacade(1), false);
            FacadeItemModel.INSTANCE.forget();
            report.stack("facade-model-b-first", variantFacade(1), false);
            report.stack("facade-model-a-after-b", variantFacade(0), false);
            FacadeItemModel.INSTANCE.forget();

            // drawn twice before the change, so that a plate kept on the second sight is kept
            ItemStack live = facadeOf(new ItemStack(block("live_tinted")));
            setColour(0xE04040);
            report.stack("facade-live-before", live, false);
            report.stack("facade-live-again", live, false);
            setColour(0x4040E0);
            report.stack("facade-live-after", live, false);
            setColour(0xFFFFFF);

            ItemStack broken = facadeOf(new ItemStack(block("broken_block")));
            report.stack("facade-broken", broken, false);
            report.ofMissing("facade-broken", broken);
            report.stack("facade-next", facadeOf(new ItemStack(Blocks.STONE)), false);

            report.stack("toolbelt-plain", ItemPoseProbe.toolbelt(null, false), true);
            report.stack("toolbelt-enchanted-tool", ItemPoseProbe.toolbelt(Enchantments.EFFICIENCY, false), true);
            report.stack("toolbelt-enchanted-belt", ItemPoseProbe.toolbelt(null, true), true);

            // many draws of a facade that throws are one log entry
            for (int i = 0; i < 100; i++) resolve(broken);
            facadeCache(out, live);

            String line =
                    "item fixtures: entries=" + report.entries + " empty=" + report.empty + " failed=" + report.failed;
            out.print(line + "\n");
            out.flush();
            vertices.close();
            GTLog.logger.info(line);
        } catch (IOException | IllegalAccessException | RuntimeException e) {
            GTLog.logger.error("item fixtures: could not run", e);
            GTLog.logger.info("item fixtures: could not run: {}", e.toString());
        }
    }

    /** A machine of this kind with a tile entity in the client's world: only a valid one is captured. */
    private static MetaTileEntity inWorld(MetaTileEntity sample) {
        Minecraft minecraft = Minecraft.getMinecraft();
        MetaTileEntityHolder holder = new MetaTileEntityHolder();
        holder.setWorld(minecraft.world);
        holder.setPos(new BlockPos(minecraft.player));
        return holder.setMetaTileEntity(sample);
    }

    /** What the block model shows for a placed machine, as the machine is described or captured. */
    private static void placed(Report report, String name, MetaTileEntity machine) {
        report.entries++;
        BlockRenderLayer before = MinecraftForgeClient.getRenderLayer();
        try {
            IBlockState state = null;
            for (MTERegistry registry : GregTechAPI.mteManager.getRegistries()) {
                if (registry.getModid().equals(machine.metaTileEntityId.getNamespace())) {
                    state = registry.getBlock().getDefaultState();
                }
            }
            IExtendedBlockState extended = (IExtendedBlockState) Objects.requireNonNull(state);
            int layers = 1 << BlockRenderLayer.CUTOUT_MIPPED.ordinal() | 1 << BlockRenderLayer.CUTOUT.ordinal();
            MachineLook.Builder builder =
                    new MachineLook.Builder().colour(MachineLook.PAINT, machine.getPaintingColorForRendering());
            machine.describeOwnLook(builder);
            MachineLook look = builder.build(machine, false, 0x3F, builder.capturesBody() ? layers : 0);
            IBlockState shown = extended.withProperty(BlockMachine.LOOK, look);
            List<ItemVertices.Drawn> buffers = new ArrayList<>();
            for (BlockRenderLayer layer : BlockRenderLayer.values()) {
                ForgeHooksClient.setRenderLayer(layer);
                List<BakedQuad> quads = new ArrayList<>(MachineModel.INSTANCE.getQuads(shown, null, 0));
                for (EnumFacing side : EnumFacing.VALUES) {
                    quads.addAll(MachineModel.INSTANCE.getQuads(shown, side, 0));
                }
                for (BakedQuad quad : quads) {
                    ByteBuffer bytes = ByteBuffer.allocate(quad.getVertexData().length * 4)
                            .order(java.nio.ByteOrder.nativeOrder());
                    bytes.asIntBuffer().put(quad.getVertexData());
                    buffers.add(new ItemVertices.Drawn(quad.getFormat(), bytes.array()));
                }
            }
            report.line(name, "", buffers, look.capture() ? " look=captured" : " look=described");
        } catch (IOException | RuntimeException e) {
            report.fail(name, e);
        } finally {
            ForgeHooksClient.setRenderLayer(before);
        }
    }

    /** Draws the fixture that throws, records what that leaves behind and mends it. */
    private static void recordThrow() {
        Minecraft minecraft = Minecraft.getMinecraft();
        RenderItem items = minecraft.getRenderItem();
        try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(
                minecraft.gameDir.toPath().resolve("item-throw.txt"), StandardCharsets.UTF_8))) {
            MetaTileEntity fixture = registered(THROWING);
            ItemStack next = Arrays.stream(MetaTileEntities.MACERATOR)
                    .filter(Objects::nonNull)
                    .findFirst()
                    .orElseThrow()
                    .getStackForm();
            Field context = ReflectionHelper.findField(MetaTileEntity.class, "renderContextStack");
            Field drawing = ReflectionHelper.findField(BufferBuilder.class, "isDrawing", "field_179010_r");
            String before = drawn(next);
            int modelView = GL11.glGetInteger(GL11.GL_MODELVIEW_STACK_DEPTH);
            int projection = GL11.glGetInteger(GL11.GL_PROJECTION_STACK_DEPTH);
            float depth = items.zLevel;

            int called = thrown();
            // the screen has begun the game's tessellator when it asks for the quads: a drawing that wrote into it
            // before throwing would leave more there than the missing model standing in for it
            List<ItemVertices.Drawn> failed =
                    ItemVertices.captured(() -> ItemPoseProbe.draw(fixture.getStackForm(), ItemPoseProbe.Pose.SCREEN));
            String thrown = drawn(fixture.getStackForm());
            for (int i = 2; i < THROWS && !thrown.startsWith("escaped "); i++) {
                thrown = drawn(fixture.getStackForm());
            }
            called = thrown() - called;
            out.print("throwing drawing calls: " + called + "\n");
            out.print("outcome: " + (called == 0 ? "not-called" : thrown.startsWith("escaped ") ? "escaped" : "caught")
                    + "\n");
            out.print("throwing item: " + thrown + "\n");
            out.print(
                    "throwing item quads: " + quads(failed) + " of the missing model's " + missingQuads(items) + "\n");
            out.print("context stack left set: " + (context.get(fixture) != null) + "\n");
            out.print("tessellator left drawing: "
                    + drawing.getBoolean(Tessellator.getInstance().getBuffer()) + "\n");
            out.print(String.format(
                    Locale.ROOT,
                    "matrices left pushed: modelview=%d projection=%d; item depth left raised by %.1f%n",
                    GL11.glGetInteger(GL11.GL_MODELVIEW_STACK_DEPTH) - modelView,
                    GL11.glGetInteger(GL11.GL_PROJECTION_STACK_DEPTH) - projection,
                    items.zLevel - depth));
            String after = drawn(next);
            out.print("next item: " + (after.equals(before) ? "as before" : after) + "\n");

            // mend, so that the client can go on
            if (drawing.getBoolean(Tessellator.getInstance().getBuffer())) {
                Tessellator.getInstance().getBuffer().finishDrawing();
                Tessellator.getInstance().getBuffer().reset();
            }
            context.set(fixture, null);
            pop(GL11.GL_PROJECTION, GL11.GL_PROJECTION_STACK_DEPTH, projection);
            pop(GL11.GL_MODELVIEW, GL11.GL_MODELVIEW_STACK_DEPTH, modelView);
            items.zLevel = depth;
            GlStateManager.disableBlend();
            out.print("next item once mended: " + (drawn(next).equals(before) ? "as before" : "differs") + "\n");
            out.flush();
            GTLog.logger.info("item throw: done");
        } catch (IOException | IllegalAccessException | RuntimeException e) {
            GTLog.logger.error("item throw: could not run", e);
            GTLog.logger.info("item throw: could not run: {}", e.toString());
        }
    }

    private static int quads(List<ItemVertices.Drawn> buffers) {
        int quads = 0;
        for (ItemVertices.Drawn buffer : buffers) {
            quads += buffer.vertices().length / buffer.format().getSize() / 4;
        }
        return quads;
    }

    private static int missingQuads(RenderItem items) {
        IBakedModel missing = items.getItemModelMesher().getModelManager().getMissingModel();
        int quads = missing.getQuads(null, null, 0).size();
        for (EnumFacing side : EnumFacing.VALUES) {
            quads += missing.getQuads(null, side, 0).size();
        }
        return quads;
    }

    /** The digest of a stack's picture, or what escaped its drawing. */
    private static String drawn(ItemStack stack) {
        try {
            int[] pixels = ItemPoseProbe.draw(stack, ItemPoseProbe.Pose.SCREEN);
            ByteBuffer picture = ByteBuffer.allocate(pixels.length * 4);
            picture.asIntBuffer().put(pixels);
            return "picture " + ItemParity.digest(picture.array()) + " pixels=" + ItemPoseProbe.covered(pixels);
        } catch (RuntimeException e) {
            Throwable cause = e;
            while (cause.getCause() != null) cause = cause.getCause();
            return "escaped " + e.getClass().getName() + ", cause " + cause;
        }
    }

    private static void pop(int mode, int query, int depth) {
        GlStateManager.matrixMode(mode);
        while (GL11.glGetInteger(query) > depth) {
            GlStateManager.popMatrix();
        }
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
    }
}
