package gregtech.client.renderer.look;

import gregtech.api.GregTechAPI;
import gregtech.api.block.machines.BlockMachine;
import gregtech.api.look.MachineLook;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntityHolder;
import gregtech.api.metatileentity.registry.MTERegistry;
import gregtech.api.util.GTLog;
import gregtech.client.renderer.CapturedQuads;
import gregtech.client.renderer.handler.MetaTileEntityRenderer;
import java.io.IOException;
import java.io.PrintWriter;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.client.ForgeHooksClient;
import net.minecraftforge.client.MinecraftForgeClient;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.property.IExtendedBlockState;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.Nullable;

/**
 * The machine parity check, a probe for the game tests (on with {@code -Dgregtech.lookParity=true}, run when a chat
 * line with {@code gtmachineparity} reaches the client, as the server's {@code say} sends one): for every machine in the client's world, in every game layer and in no
 * layer, the quads the machine's drawing gives, its body and its covers as the machine renderer draws them, against
 * the quads of the machine block's model for the look in its extended state, sides that cannot be seen left out and
 * tints applied. Quads are compared as the look parity check compares them. A machine whose look draws a mesh differs
 * from its drawing on purpose: it is counted and not compared. It writes {@code machine-parity.txt} in
 * the game folder and a line to the log.
 */
@SideOnly(Side.CLIENT)
public final class MachineParity {

    private static final int SHOWN = 6;

    private MachineParity() {}

    /** Listens for the chat line that runs the check, where the probe is on. */
    public static void register() {
        if (LookParity.ON) {
            MinecraftForge.EVENT_BUS.register(MachineParity.class);
        }
    }

    @SubscribeEvent
    public static void onChat(ClientChatReceivedEvent event) {
        if (event.getMessage().getUnformattedText().contains("gtmachineparity")) {
            run();
        }
    }

    /**
     * Runs the check over the machines in the client's world, then over every registered machine as an item draws it,
     * with no world, in the game layers it draws in with no world. Client thread.
     */
    public static String run() {
        WorldClient world = Minecraft.getMinecraft().world;
        Path report = Minecraft.getMinecraft().gameDir.toPath().resolve("machine-parity.txt");
        Tally placed = new Tally(), registered = new Tally();
        BlockRenderLayer forgeLayer = MinecraftForgeClient.getRenderLayer();
        try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(report, StandardCharsets.UTF_8))) {
            for (TileEntity tile : new ArrayList<>(world.loadedTileEntityList)) {
                if (!(tile instanceof MetaTileEntityHolder holder)) continue;
                MetaTileEntity machine = holder.getMetaTileEntity();
                if (machine == null || !machine.isValid()) continue;
                BlockPos pos = tile.getPos();
                IBlockState state = world.getBlockState(pos);
                IBlockState extended = state.getBlock().getExtendedState(state.getActualState(world, pos), world, pos);
                MachineLook look = MachineModel.look(extended);
                if (look == null) continue;
                String name = machine.metaTileEntityId + " at " + pos.getX() + " " + pos.getY() + " " + pos.getZ();
                IBakedModel game = Minecraft.getMinecraft()
                        .getBlockRendererDispatcher()
                        .getModelForState(state.getActualState(world, pos));
                if (game != MachineModel.INSTANCE) {
                    placed.unmodelled++;
                    out.println(name + ": the game draws it with " + game + ", not the machine model");
                }
                compare(out, placed, name, machine, look, extended, layers(machine));
            }
            int itemLayers = 1 << BlockRenderLayer.CUTOUT_MIPPED.ordinal() | 1 << BlockRenderLayer.CUTOUT.ordinal();
            for (MTERegistry registry : GregTechAPI.mteManager.getRegistries()) {
                IBlockState state = registry.getBlock().getDefaultState();
                if (!(state instanceof IExtendedBlockState blockState)) continue;
                for (MetaTileEntity machine : registry) {
                    EnumFacing original = machine.getFrontFacing();
                    try {
                        for (EnumFacing front : EnumFacing.VALUES) {
                            if (front != original && !(machine.hasFrontFacing() && machine.isValidFrontFacing(front)))
                                continue;
                            face(machine, front);
                            compareItem(out, registered, machine, blockState, itemLayers, front);
                        }
                    } finally {
                        face(machine, original);
                    }
                }
            }
            String line = "machine parity: machines=" + placed.machines + " described=" + placed.described
                    + " covered=" + placed.covered + " same=" + placed.same + " differ=" + placed.differ
                    + " unmodelled=" + placed.unmodelled
                    + "; registered described=" + registered.described + " same=" + registered.same + " differ="
                    + registered.differ + "; meshed=" + placed.meshed + " registered meshed=" + registered.meshed;
            out.println(line);
            GTLog.logger.info(line);
            return line;
        } catch (IOException | RuntimeException e) {
            GTLog.logger.error("machine parity: could not run", e);
            return "machine parity: could not run: " + e;
        } finally {
            ForgeHooksClient.setRenderLayer(forgeLayer);
        }
    }

    private static final Field FRONT_FACING = frontFacing();

    private static Field frontFacing() {
        try {
            Field field = MetaTileEntity.class.getDeclaredField("frontFacing");
            field.setAccessible(true);
            return field;
        } catch (NoSuchFieldException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Turns a registered machine to face a side, setting the field alone: its {@code setFrontFacing} may reach for a
     * world, which a registered machine has none of.
     */
    private static void face(MetaTileEntity machine, EnumFacing front) {
        try {
            FRONT_FACING.set(machine, front);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Compares a registered machine, with no world, as it is described facing one way. */
    private static void compareItem(
            PrintWriter out,
            Tally registered,
            MetaTileEntity machine,
            IExtendedBlockState blockState,
            int itemLayers,
            EnumFacing front) {
        String name = machine.metaTileEntityId + " as an item facing " + front.getName();
        MachineLook look;
        try {
            MachineLook.Builder builder =
                    new MachineLook.Builder().colour(MachineLook.PAINT, machine.getPaintingColorForRendering());
            machine.describeOwnLook(builder);
            look = builder.build(machine, false, 0x3F, builder.capturesBody() ? itemLayers : 0);
        } catch (RuntimeException e) {
            registered.differ++;
            out.println(name + ": its look could not be described: " + e);
            return;
        }
        if (look.capture()) return; // a capture is its drawing
        compare(out, registered, name, machine, look, blockState.withProperty(BlockMachine.LOOK, look), itemLayers);
    }

    private static final class Tally {

        int machines, described, covered, same, differ, unmodelled, meshed;
    }

    private static void compare(
            PrintWriter out,
            Tally tally,
            String name,
            MetaTileEntity machine,
            MachineLook look,
            IBlockState extended,
            int drawnLayers) {
        tally.machines++;
        if (look.covers()) tally.covered++;
        if (!look.capture()) tally.described++;
        if (MeshLook.isMeshed(look)) {
            tally.meshed++;
            out.println(name + ": draws a mesh, not compared");
            return;
        }
        MachineLook drawn =
                new MachineLook(List.of(), look.colours(), machine, true, look.covers(), look.shownMask(), drawnLayers);
        int shown = 0;
        for (BlockRenderLayer layer : layersAndNone()) {
            if (layer != null && (drawnLayers >> layer.ordinal() & 1) == 0 && machine.getWorld() == null) continue;
            ForgeHooksClient.setRenderLayer(layer);
            String layerName = layer == null ? "ALL" : layer.name();
            List<String> old = new ArrayList<>();
            List<String> model = new ArrayList<>();
            try {
                for (BakedQuad quad : CapturedQuads.of(MetaTileEntityRenderer.capture(machine, drawn, layer, false))) {
                    old.add(LookParity.key(layerName, quad));
                }
                for (EnumFacing side : sidesAndNone()) {
                    // With no layer, the drawing draws hidden faces too, as a model gives every face.
                    if (side != null && layer != null && !look.shows(side)) continue;
                    for (BakedQuad quad : MachineModel.INSTANCE.getQuads(extended, side, 0)) {
                        model.add(LookParity.key(layerName, quad, look.colours()));
                    }
                }
            } catch (RuntimeException e) {
                tally.differ++;
                out.println(name + " " + layerName + ": could not be drawn: " + e);
                continue;
            }
            Collections.sort(old);
            Collections.sort(model);
            if (old.equals(model)) {
                tally.same++;
                continue;
            }
            tally.differ++;
            if (shown++ < SHOWN) {
                out.println(name + " " + layerName + ": differs");
                List<String> onlyOld = new ArrayList<>(old);
                model.forEach(onlyOld::remove);
                List<String> onlyModel = new ArrayList<>(model);
                old.forEach(onlyModel::remove);
                onlyOld.forEach(quad -> out.println("  drawn only:  " + quad));
                onlyModel.forEach(quad -> out.println("  model only:  " + quad));
            }
        }
    }

    private static int layers(MetaTileEntity machine) {
        int mask = 0;
        for (BlockRenderLayer layer : BlockRenderLayer.values()) {
            if (machine.canRenderInLayer(layer)) mask |= 1 << layer.ordinal();
        }
        return mask;
    }

    private static List<@Nullable BlockRenderLayer> layersAndNone() {
        List<BlockRenderLayer> layers = new ArrayList<>(Arrays.asList(BlockRenderLayer.values()));
        layers.add(null);
        return layers;
    }

    private static List<@Nullable EnumFacing> sidesAndNone() {
        List<EnumFacing> sides = new ArrayList<>(Arrays.asList(EnumFacing.VALUES));
        sides.add(null);
        return sides;
    }
}
