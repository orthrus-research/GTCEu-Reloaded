package gregtech.client.renderer.look;

import gregtech.api.look.PipeLookState;
import gregtech.api.pipenet.block.BlockPipe;
import gregtech.api.pipenet.tile.IPipeTile;
import gregtech.api.util.GTLog;
import gregtech.client.renderer.CapturedQuads;
import gregtech.client.renderer.pipe.CableRenderer;
import gregtech.client.renderer.pipe.FluidPipeRenderer;
import gregtech.client.renderer.pipe.ItemPipeRenderer;
import gregtech.client.renderer.pipe.LaserPipeRenderer;
import gregtech.client.renderer.pipe.OpticalPipeRenderer;
import gregtech.client.renderer.pipe.PipeRenderer;
import gregtech.common.pipelike.cable.BlockCable;
import gregtech.common.pipelike.fluidpipe.BlockFluidPipe;
import gregtech.common.pipelike.itempipe.BlockItemPipe;
import gregtech.common.pipelike.laser.BlockLaserPipe;
import gregtech.common.pipelike.optical.BlockOpticalPipe;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.vertex.VertexFormat;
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
 * The pipe parity check, a probe for the game tests (on with {@code -Dgregtech.lookParity=true}, run when a chat line
 * with {@code gtpipeparity} reaches the client): for every pipe in the client's world, in every game layer and in no
 * layer, the quads its renderer draws, body, frame, emissive faces and covers, against the quads of the pipe model for
 * the look in its extended state, every side asked for, since the drawing culls nothing; then, for one placed pipe of
 * each look, the same in the {@code CUTOUT} layer and in no layer for each of the 729 states of unconnected, connected
 * and blocked sides, each also with every connected side thinner and with every connected side covered, active and
 * not. The drawing's quads of no area are left out, as the model leaves them out. Quads are compared as the look
 * parity check compares them, tints applied. It writes {@code pipe-parity.txt} in the game folder and a line to the
 * log.
 */
@SideOnly(Side.CLIENT)
public final class PipeParity {

    private static final int SHOWN = 6;
    private static final int ALL_SIDES = 0x3F;

    private PipeParity() {}

    /** Listens for the chat line that runs the check, where the probe is on. */
    public static void register() {
        if (LookParity.ON) {
            MinecraftForge.EVENT_BUS.register(PipeParity.class);
        }
    }

    @SubscribeEvent
    public static void onChat(ClientChatReceivedEvent event) {
        if (event.getMessage().getUnformattedText().contains("gtpipeparity")) {
            run();
        }
    }

    private static final class Tally {

        int pipes, framed, covered, active, same, differ, unmodelled, zeroArea;
        int states, statesSame, statesDiffer;
        final Set<String> looks = new HashSet<>();
    }

    /** Runs the check over the pipes in the client's world. Client thread. */
    public static String run() {
        WorldClient world = Minecraft.getMinecraft().world;
        Path report = Minecraft.getMinecraft().gameDir.toPath().resolve("pipe-parity.txt");
        Tally tally = new Tally();
        BlockRenderLayer forgeLayer = MinecraftForgeClient.getRenderLayer();
        long start = System.nanoTime();
        try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(report, StandardCharsets.UTF_8))) {
            Set<String> swept = new HashSet<>();
            for (TileEntity tile : new ArrayList<>(world.loadedTileEntityList)) {
                if (!(tile instanceof IPipeTile<?, ?> pipeTile) || tile.isInvalid()) continue;
                BlockPos pos = tile.getPos();
                IBlockState state = world.getBlockState(pos);
                if (!(state.getBlock() instanceof BlockPipe<?, ?> block)) continue;
                PipeRenderer renderer = renderer(block);
                if (renderer == null) continue;
                IBlockState actual = state.getActualState(world, pos);
                IBlockState extended = block.getExtendedState(actual, world, pos);
                PipeLookState look = PipeModel.look(extended);
                if (look == null) continue;
                String name = block.getRegistryName() + " at " + pos.getX() + " " + pos.getY() + " " + pos.getZ();
                tally.pipes++;
                if (look.key() != null) tally.looks.add(look.key().key());
                if (look.frame() != null) tally.framed++;
                if (look.covers()) tally.covered++;
                if (look.active()) tally.active++;
                IBakedModel game =
                        Minecraft.getMinecraft().getBlockRendererDispatcher().getModelForState(actual);
                if (game != PipeModel.INSTANCE) {
                    tally.unmodelled++;
                    out.println(name + ": the game draws it with " + game + ", not the pipe model");
                }
                for (BlockRenderLayer layer : layersAndNone()) {
                    if (compare(out, tally, name, renderer, pipeTile, look, extended, look, null, layer)) {
                        tally.same++;
                    } else {
                        tally.differ++;
                    }
                }
                if (look.key() != null && swept.add(look.key().key() + (look.frame() != null ? "+frame" : ""))) {
                    sweep(out, tally, name, renderer, pipeTile, look, (IExtendedBlockState) extended);
                }
            }
            String line = "pipe parity: pipes=" + tally.pipes + " looks=" + tally.looks.size() + " framed="
                    + tally.framed + " covered=" + tally.covered + " active=" + tally.active + " same=" + tally.same
                    + " differ=" + tally.differ + " unmodelled=" + tally.unmodelled + "; swept states="
                    + tally.states + " same=" + tally.statesSame + " differ=" + tally.statesDiffer
                    + "; zero-area="
                    + tally.zeroArea + " ms=" + (System.nanoTime() - start) / 1_000_000;
            out.println(line);
            GTLog.logger.info(line);
            return line;
        } catch (IOException | RuntimeException e) {
            GTLog.logger.error("pipe parity: could not run", e);
            return "pipe parity: could not run: " + e;
        } finally {
            ForgeHooksClient.setRenderLayer(forgeLayer);
        }
    }

    /** Compares a pipe in every state of its sides, with its tile's colours, frame and paint, and no covers. */
    private static void sweep(
            PrintWriter out,
            Tally tally,
            String name,
            PipeRenderer renderer,
            IPipeTile<?, ?> pipeTile,
            PipeLookState look,
            IExtendedBlockState extended) {
        boolean emissive = look.key().key().contains("/laser/");
        for (int[] sides : states()) {
            for (boolean active : emissive ? new boolean[] {false, true} : new boolean[] {look.active()}) {
                PipeLookState variant = new PipeLookState(
                        look.key(),
                        sides[0],
                        sides[1],
                        active,
                        look.colours(),
                        look.frame(),
                        ALL_SIDES,
                        false,
                        look.holder());
                IBlockState state = extended.withProperty(BlockPipe.LOOK, variant);
                String label = name + " connections=" + Integer.toHexString(sides[0]) + " blocked="
                        + Integer.toHexString(sides[1]) + (active ? " active" : "");
                for (BlockRenderLayer layer : new BlockRenderLayer[] {BlockRenderLayer.CUTOUT, null}) {
                    tally.states++;
                    if (compare(out, tally, label, renderer, pipeTile, variant, state, variant, active, layer)) {
                        tally.statesSame++;
                    } else {
                        tally.statesDiffer++;
                    }
                }
            }
        }
    }

    /** The connection bits and blocked sides of each swept state, as the pipe look digest test sweeps them. */
    static List<int[]> states() {
        List<int[]> states = new ArrayList<>();
        for (int state = 0; state < 729; state++) {
            int connected = 0, blocked = 0;
            int rest = state;
            for (int side = 0; side < 6; side++) {
                int choice = rest % 3;
                rest /= 3;
                if (choice >= 1) connected |= 1 << side;
                if (choice == 2) blocked |= 1 << side;
            }
            states.add(new int[] {connected, blocked});
            if (connected != 0) {
                states.add(new int[] {connected | connected << 6, blocked});
                states.add(new int[] {connected | connected << 12, blocked});
            }
        }
        return states;
    }

    private static int shown;

    /** @return whether the drawing and the model give the same quads in a layer, or in none */
    private static boolean compare(
            PrintWriter out,
            Tally tally,
            String name,
            PipeRenderer renderer,
            IPipeTile<?, ?> pipeTile,
            PipeLookState drawn,
            IBlockState extended,
            PipeLookState look,
            @Nullable Boolean active,
            @Nullable BlockRenderLayer layer) {
        ForgeHooksClient.setRenderLayer(layer);
        String layerName = layer == null ? "ALL" : layer.name();
        List<String> old = new ArrayList<>();
        List<String> model = new ArrayList<>();
        try {
            for (BakedQuad quad : CapturedQuads.of(
                    renderer.captureDrawing(pipeTile, drawn.connections(), drawn.blocked(), active, layer, drawn))) {
                if (zeroArea(quad)) {
                    tally.zeroArea++;
                    continue;
                }
                old.add(LookParity.key(layerName, quad));
            }
            for (EnumFacing side : sidesAndNone()) {
                for (BakedQuad quad : PipeModel.INSTANCE.getQuads(extended, side, 0)) {
                    model.add(LookParity.key(layerName, quad, look.colours()));
                }
            }
        } catch (RuntimeException e) {
            out.println(name + " " + layerName + ": could not be drawn: " + e);
            return false;
        }
        Collections.sort(old);
        Collections.sort(model);
        if (old.equals(model)) return true;
        if (shown++ < SHOWN * 4) {
            out.println(name + " " + layerName + ": differs");
            List<String> onlyOld = new ArrayList<>(old);
            model.forEach(onlyOld::remove);
            List<String> onlyModel = new ArrayList<>(model);
            old.forEach(onlyModel::remove);
            onlyOld.stream().limit(SHOWN).forEach(quad -> out.println("  drawn only:  " + quad));
            onlyModel.stream().limit(SHOWN).forEach(quad -> out.println("  model only:  " + quad));
        }
        return false;
    }

    /** Whether a quad has no area: its corners lie on a line or a point. */
    private static boolean zeroArea(BakedQuad quad) {
        VertexFormat format = quad.getFormat();
        int stride = format.getIntegerSize();
        int[] data = quad.getVertexData();
        double[][] p = new double[4][3];
        for (int v = 0; v < 4; v++) {
            for (int axis = 0; axis < 3; axis++) p[v][axis] = Float.intBitsToFloat(data[v * stride + axis]);
        }
        // twice the area of the two triangles the quad is made of
        return cross(p[0], p[1], p[2]) + cross(p[0], p[2], p[3]) < 1e-9;
    }

    private static double cross(double[] a, double[] b, double[] c) {
        double ux = b[0] - a[0], uy = b[1] - a[1], uz = b[2] - a[2];
        double vx = c[0] - a[0], vy = c[1] - a[1], vz = c[2] - a[2];
        double x = uy * vz - uz * vy, y = uz * vx - ux * vz, z = ux * vy - uy * vx;
        return Math.sqrt(x * x + y * y + z * z);
    }

    private static @Nullable PipeRenderer renderer(BlockPipe<?, ?> block) {
        if (block instanceof BlockCable) return CableRenderer.INSTANCE;
        if (block instanceof BlockFluidPipe) return FluidPipeRenderer.INSTANCE;
        if (block instanceof BlockItemPipe) return ItemPipeRenderer.INSTANCE;
        if (block instanceof BlockOpticalPipe) return OpticalPipeRenderer.INSTANCE;
        if (block instanceof BlockLaserPipe) return LaserPipeRenderer.INSTANCE;
        return null;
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
