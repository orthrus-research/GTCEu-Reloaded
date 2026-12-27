package gregtech.client.renderer.look;

import gregtech.api.GTValues;
import gregtech.api.GregTechAPI;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.registry.MTERegistry;
import gregtech.api.pipenet.block.BlockPipe;
import gregtech.api.pipenet.block.material.BlockMaterialPipe;
import gregtech.api.unification.material.Material;
import gregtech.api.util.GTLog;
import gregtech.common.blocks.MetaBlocks;
import gregtech.common.metatileentities.MetaTileEntityClipboard;
import gregtech.common.metatileentities.storage.MetaTileEntityCrate;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.vertex.VertexFormat;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.Nullable;

/**
 * The item parity check, a probe for the game tests (on with {@code -Dgregtech.lookParity=true}, run when a chat line
 * with {@code gtitemparity} reaches the client). For every registered machine and pipe item, each machine also painted
 * and each crate also taped, it draws the stack once as a screen does, through the game's item renderer, catches what
 * is handed to the game's tessellator and records the number of quads and a digest of the vertices (position, colour,
 * texture coordinates and normal, in the order drawn).
 * The clipboard's boxes are drawn in an order that changes with each game, so its quads are sorted before the digest and
 * its line says {@code order=any}.
 * It writes {@code item-parity.txt} in the game folder and a line to the log. It records only the drawing: there is no
 * item model to compare with it.
 */
@SideOnly(Side.CLIENT)
public final class ItemParity {

    private static final int PAINT = 0xD02020;

    private static volatile boolean requested;

    private ItemParity() {}

    /** Listens for the chat line that runs the check, where the probe is on. */
    public static void register() {
        if (LookParity.ON) {
            MinecraftForge.EVENT_BUS.register(ItemParity.class);
        }
    }

    @SubscribeEvent
    public static void onChat(ClientChatReceivedEvent event) {
        if (event.getMessage().getUnformattedText().contains("gtitemparity")) {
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

    /** One item to record: its name in the report and the stack drawn. */
    private record Drawing(String name, ItemStack stack, boolean anyOrder) {

        Drawing(String name, ItemStack stack) {
            this(name, stack, false);
        }
    }

    /**
     * Draws and records every item: this mod's in {@code item-parity.txt} and {@code item-vertices.bin}, an addon's in
     * {@code item-parity-addon.txt} and {@code item-vertices-addon.bin}, so that this mod's results do not depend on the
     * addons beside it. Client thread, outside a
     * frame.
     */
    public static String run() {
        Path game = Minecraft.getMinecraft().gameDir.toPath();
        List<Drawing> drawings = new ArrayList<>();
        addMachines(drawings);
        addPipes(drawings);
        List<Drawing> own = new ArrayList<>(), addon = new ArrayList<>();
        for (Drawing drawing : drawings) {
            boolean ours = drawing.name().startsWith(GTValues.MODID + ":")
                    && !drawing.name().endsWith(" (addon)");
            (ours ? own : addon).add(drawing);
        }
        try {
            record("item addon", addon, game.resolve("item-parity-addon.txt"), game.resolve("item-vertices-addon.bin"));
            // last: its line in the log tells the test that all four files are there
            return record("item parity", own, game.resolve("item-parity.txt"), game.resolve("item-vertices.bin"));
        } catch (IOException | RuntimeException e) {
            GTLog.logger.error("item parity: could not run", e);
            return "item parity: could not run: " + e;
        }
    }

    private static String record(String title, List<Drawing> drawings, Path report, Path vertices) throws IOException {
        int quads = 0, empty = 0, failed = 0;
        String line;
        try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(report, StandardCharsets.UTF_8));
                ItemVertices kept = new ItemVertices(vertices)) {
            MessageDigest all = sha256();
            for (Drawing drawing : drawings) {
                String entry;
                try {
                    ItemVertices.Drawn drawn = drawn(drawing);
                    if (drawn == null) {
                        failed++;
                        entry = drawing.name() + " failed: not drawn";
                    } else {
                        int count = drawn.vertices().length / drawn.format().getSize() / 4;
                        quads += count;
                        if (count == 0) empty++;
                        kept.add(drawing.name(), drawn.format(), drawn.vertices(), drawing.anyOrder());
                        entry = drawing.name() + " quads=" + count + " sha=" + digest(drawn.vertices())
                                + (drawing.anyOrder() ? " order=any" : "");
                    }
                } catch (RuntimeException e) {
                    failed++;
                    entry = drawing.name() + " failed: " + e;
                }
                out.print(entry + "\n");
                all.update((entry + "\n").getBytes(StandardCharsets.UTF_8));
            }
            line = title + ": items=" + drawings.size() + " quads=" + quads + " empty=" + empty + " failed=" + failed
                    + " digest=" + HexFormat.of().formatHex(all.digest(), 0, 8);
            out.print(line + "\n");
        }
        GTLog.logger.info(line);
        return line;
    }

    /**
     * What the game's item renderer hands to the tessellator for a stack, as one run of vertices, or {@code null} where
     * it hands over nothing.
     */
    private static ItemVertices.@Nullable Drawn drawn(Drawing drawing) {
        List<ItemVertices.Drawn> buffers = ItemVertices.captured(
                () -> Minecraft.getMinecraft().getRenderItem().renderItemIntoGUI(drawing.stack(), 0, 0));
        if (buffers.isEmpty()) return null;
        VertexFormat format = buffers.get(0).format();
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        for (ItemVertices.Drawn buffer : buffers) {
            if (!buffer.format().equals(format)) {
                throw new IllegalStateException("drawn in two formats: " + format + " and " + buffer.format());
            }
            all.writeBytes(buffer.vertices());
        }
        byte[] vertices = all.toByteArray();
        return new ItemVertices.Drawn(format, drawing.anyOrder() ? ItemVertices.sorted(vertices, format) : vertices);
    }

    private static void addMachines(List<Drawing> drawings) {
        for (MTERegistry registry : GregTechAPI.mteManager.getRegistries()) {
            for (MetaTileEntity machine : registry) {
                // the fixture that throws while drawing is recorded apart, so that it cannot spoil another result
                if (machine.metaTileEntityId.toString().equals(ItemFixtureProbe.THROWING)) continue;
                String id = machine.metaTileEntityId.toString();
                ItemStack stack = machine.getStackForm();
                // drawn from a mesh, so it differs from a build without one on purpose: the name says so
                String meshed = MeshLook.isMeshed(machine) ? " (mesh)" : "";
                // its renderer walks a hash map whose keys hash by identity
                boolean anyOrder = machine instanceof MetaTileEntityClipboard;
                drawings.add(new Drawing(id + meshed, stack, anyOrder));
                NBTTagCompound painted = new NBTTagCompound();
                painted.setInteger(MetaTileEntity.TAG_KEY_PAINTING_COLOR, PAINT);
                ItemStack paint = stack.copy();
                paint.setTagCompound(painted);
                drawings.add(new Drawing(id + " painted" + meshed, paint, anyOrder));
                if (machine instanceof MetaTileEntityCrate) {
                    NBTTagCompound taped = new NBTTagCompound();
                    taped.setBoolean("Taped", true);
                    ItemStack tape = stack.copy();
                    tape.setTagCompound(taped);
                    drawings.add(new Drawing(id + " taped", tape));
                }
            }
        }
    }

    private static void addPipes(List<Drawing> drawings) {
        List<BlockMaterialPipe<?, ?>> pipes = new ArrayList<>();
        MetaBlocks.CABLES.keySet().stream().sorted().forEach(mod -> {
            pipes.addAll(Arrays.asList(MetaBlocks.CABLES.get(mod)));
            pipes.addAll(Arrays.asList(MetaBlocks.FLUID_PIPES.get(mod)));
            pipes.addAll(Arrays.asList(MetaBlocks.ITEM_PIPES.get(mod)));
        });
        for (BlockMaterialPipe<?, ?> pipe : pipes) {
            pipe.getEnabledMaterials().stream().sorted().forEach(material -> addPipe(drawings, pipe, material));
        }
        for (BlockPipe<?, ?> pipe : MetaBlocks.LASER_PIPES) {
            drawings.add(new Drawing(pipe.getRegistryName() + "", new ItemStack(pipe)));
        }
        for (BlockPipe<?, ?> pipe : MetaBlocks.OPTICAL_PIPES) {
            drawings.add(new Drawing(pipe.getRegistryName() + "", new ItemStack(pipe)));
        }
    }

    private static void addPipe(List<Drawing> drawings, BlockMaterialPipe<?, ?> pipe, Material material) {
        String name = pipe.getRegistryName() + " " + material.getModid() + ":" + material.getName();
        if (!material.getModid().equals(GTValues.MODID)) name += " (addon)";
        drawings.add(new Drawing(name, pipe.getItem(material)));
    }

    static String digest(byte[] bytes) {
        return HexFormat.of().formatHex(sha256().digest(bytes), 0, 8);
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
