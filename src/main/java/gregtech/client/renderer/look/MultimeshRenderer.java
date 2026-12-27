package gregtech.client.renderer.look;

import dev.orthlib.api.mesh.PartLayer;
import dev.orthlib.api.mesh.PartSelection;
import dev.orthlib.api.render.GameLayer;
import gregtech.api.metatileentity.multiblock.MultiblockControllerBase;
import gregtech.api.metatileentity.multiblock.MultimeshMovingParts;
import gregtech.api.metatileentity.multiblock.MultimeshShown;
import gregtech.api.util.GTLog;
import gregtech.client.renderer.ICubeRenderer;
import gregtech.client.renderer.texture.cube.SimpleOrientedCubeRenderer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraftforge.client.model.pipeline.LightUtil;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.Nullable;

/**
 * Draws what of one formed controller's model is not in the terrain: the moving parts and the state groups. The
 * controller's client tick keeps it and runs its motions; the controller's tile renderer calls it, which moves the
 * finished quads into the shared buffer, or draws them from graphics memory where that is cheaper, and bakes nothing.
 * Client thread.
 */
@SideOnly(Side.CLIENT)
public final class MultimeshRenderer implements MultimeshMovingParts {

    /** How far off a controller with moving parts is drawn, in blocks. */
    private static final double VIEW_DISTANCE = 128;
    /** Position, colour, place on the sprite and light: a vertex of the game's block format. */
    static final int STRIDE = 7;

    private static final int QUAD = 4 * STRIDE;
    private static final double INSIDE = 1e-3;
    /** How often it looks whether the blocks under the state groups show another casing now. */
    private static final int CASINGS_APART = 10;
    /**
     * The ticks after the server has sent a machine's values in which a name it left out is taken to be one the machine
     * does not give.
     */
    private static final int UNSENT_AFTER = 40;

    private static final double[] PLACE = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0};
    private static final double[] UPRIGHT = {1, 0, 0, 0, 1, 0, 0, 0, 1};
    /** The values already reported as not given, each as its model and name. */
    static final Set<String> UNSENT = new HashSet<>();
    /** The casing renderers already reported to have no look. */
    private static final Set<Class<?>> WITHOUT_LOOK = new HashSet<>();

    private static final MultimeshCatalog.Casing NOTHING = MultimeshCatalog.Casing.of(side -> List.of());

    /** What the renderer takes from the running client. */
    interface Source {

        @Nullable
        MultimeshHold holdAt(BlockPos controller);

        @Nullable
        MultimeshCatalog catalog(ResourceLocation model);

        /** @return what {@link MultimeshRenderer#casing} answers for the controller's own casing */
        MultimeshCatalog.@Nullable Casing casing(MultiblockControllerBase controller);

        MultimeshFluid fluid(FluidStack stack);
    }

    private static final Source CLIENT = new Source() {

        @Override
        public @Nullable MultimeshHold holdAt(BlockPos controller) {
            return MultimeshCells.holdAt(controller);
        }

        @Override
        public @Nullable MultimeshCatalog catalog(ResourceLocation model) {
            return Multimeshes.catalog(model);
        }

        @Override
        public MultimeshCatalog.@Nullable Casing casing(MultiblockControllerBase controller) {
            ICubeRenderer texture = controller.getBaseTexture(null);
            return MultimeshRenderer.casing(
                    texture,
                    LookState.of(
                            texture instanceof SimpleOrientedCubeRenderer
                                    ? controller.getFrontFacing()
                                    : EnumFacing.NORTH));
        }

        @Override
        public MultimeshFluid fluid(FluidStack stack) {
            TextureMap atlas = Minecraft.getMinecraft().getTextureMapBlocks();
            return MultimeshFluid.of(stack, atlas::getAtlasSprite, atlas.getMissingSprite());
        }
    };

    private final MultiblockControllerBase controller;
    private final Source source;
    private int revision;
    private LookCatalog.@Nullable Baked looks;

    private @Nullable MultimeshHold hold;
    private @Nullable MultimeshCatalog catalog;
    /** {@code null} while the controller draws nothing of the machine. */
    private @Nullable MultimeshAnimation animation;
    /** What the meshes were made of; the casing is {@code null} while there is no animation. */
    private MultimeshCatalog.@Nullable Casing casing;

    private Map<String, String> fitted = Map.of();
    private @Nullable MultimeshTurn turn;
    /** The model's tanks, and the fluid the meshes show of each. */
    private List<String> tanks = List.of();

    private FluidStack[] filled = {};
    private PointAt[] points = {};

    private Mesh[][] meshes = {};
    /** The large ones of the parts, or {@code null} where all go through the shared buffer. */
    private @Nullable MultimeshBuffer large;

    private Still[] stills = {};
    /** The casings the state groups were made with, by their block. */
    private final Map<BlockPos, MultimeshCatalog.Casing> under = new HashMap<>();

    private int age;
    /** The ticks the animation has run since the server has sent the machine's values. */
    private int animated;

    private final boolean[] passes = new boolean[2];
    private @Nullable AxisAlignedBB box;
    private boolean global;
    /** What the controller's chunk section was last told. */
    private boolean shownMoving, shownGlobal;

    /** The state the parts move by, and the one that says which faces are drawn. */
    private MultimeshCondition.State state = MultimeshCondition.State.IDLE, shownState = MultimeshCondition.State.IDLE;

    private final int[] scratch = new int[QUAD];
    private final BlockPos.MutableBlockPos light = new BlockPos.MutableBlockPos();

    MultimeshRenderer(MultiblockControllerBase controller, Source source) {
        this.controller = controller;
        this.source = source;
        this.revision = MultimeshCells.revision() - 1;
    }

    /** @return the moving parts of a controller with a model, or {@code null} in a world that is only drawn */
    public static @Nullable MultimeshRenderer of(MultiblockControllerBase controller) {
        // a world that is only drawn for a preview has no machines
        return controller.getWorld() == Minecraft.getMinecraft().world
                ? new MultimeshRenderer(controller, CLIENT)
                : null;
    }

    @Override
    public void tick() {
        // a machine its owner has suspended is told with the state it was suspended in: its parts stand by that one,
        // while its state groups show work that was in progress as paused
        MultimeshShown shown = controller.getMultimeshShown();
        boolean stopped = shown.suspended();
        state = MultimeshCondition.State.values()[shown.state().ordinal()];
        shownState = stopped && state != MultimeshCondition.State.IDLE ? MultimeshCondition.State.PAUSED : state;
        // the casing's looks are baked anew apart from the models
        if (revision != MultimeshCells.revision()
                || animation != null && looks != LookCatalog.baked()
                || ++age % CASINGS_APART == 0 && otherCasings()) {
            read();
        }
        if (animation != null) {
            animation.tick(state, stopped, shown.progress(1), shown::value);
            if (shown.toldValues() && ++animated == UNSENT_AFTER) reportUnsent(shown);
            if (otherFluids(shown)) remesh();
        }
        tickPoints(controller, points);
        // the section says whether its tile is drawn from anywhere, so it has to be built again when that changes,
        // which it also does as the structure forms and breaks
        boolean moving = moves(), anywhere = global();
        if (moving != shownMoving || anywhere != shownGlobal) {
            shownMoving = moving;
            shownGlobal = anywhere;
            controller.getWorld().markBlockRangeForRenderUpdate(controller.getPos(), controller.getPos());
        }
    }

    /** Takes the machine as it is now held, keeping the clocks of the parts it still has. */
    private void read() {
        revision = MultimeshCells.revision();
        MultimeshHold now = source.holdAt(controller.getPos());
        MultimeshCatalog baked = now == null ? null : source.catalog(now.model());
        LookCatalog.Baked casings = LookCatalog.baked();
        boolean same = baked == catalog && (now == null ? hold == null : now.equals(hold));
        // only the blocks under the state groups can have changed
        if (same && casings == looks && !otherCasings()) return;
        looks = casings;

        hold = now;
        catalog = baked;
        MultimeshAnimation next = null;
        Still[] still = {};
        under.clear();
        MultimeshMachine machine = baked == null ? null : baked.model().at(now.count());
        points = machine == null
                ? new PointAt[0]
                : points(machine, MultimeshTurn.of(now.front(), now.upwards(), now.flipped()), controller.getPos());
        casing = null;
        if (machine != null && draws(machine)) {
            casing = source.casing(controller);
            if (casing == null) {
                // the casing's looks are not baked yet: ask again in the next tick
                catalog = null;
                revision--;
            } else {
                turn = MultimeshTurn.of(now.front(), now.upwards(), now.flipped());
                fitted = now.fitted();
                tanks = baked.model().tanks();
                filled = new FluidStack[tanks.size()];
                next = new MultimeshAnimation(machine, turn, state);
                if (animation == null) {
                    animated = 0;
                } else {
                    next.takeOver(animation);
                }
                BlockPos origin = now.controller();
                still = stills(
                        baked,
                        machine,
                        turn,
                        now.fitted(),
                        offset -> under.computeIfAbsent(origin.add(offset), this::casingAt));
            }
        }
        animation = next;
        meshes = new Mesh[0][];
        stills = still;
        remesh();
        place();
    }

    /** Makes the moving parts' quads anew, with the fluid the tanks hold now. */
    private void remesh() {
        if (animation != null) {
            MultimeshShown shown = controller.getMultimeshShown();
            for (int i = 0; i < filled.length; i++) filled[i] = shown.fluid(tanks.get(i));
            meshes = meshes(catalog, animation, turn, casing, fitted, tank -> {
                FluidStack stack = shown.fluid(tank);
                return stack == null ? null : source.fluid(stack);
            });
        }
        if (large != null) large.free();
        large = MultimeshBuffer.of(meshes);
        passes[0] = passes[1] = false;
        for (Mesh[] part : meshes) {
            for (Mesh mesh : part) passes[mesh.pass] = true;
        }
        for (Still one : stills) passes[one.mesh.pass] = true;
    }

    private boolean otherFluids(MultimeshShown shown) {
        for (int i = 0; i < filled.length; i++) {
            // the server tells of a tank only when its fluid or its tag is another
            if (shown.fluid(tanks.get(i)) != filled[i]) return true;
        }
        return false;
    }

    /** A point of the machine as it stands in the world. */
    record PointAt(String name, Vec3d place, Vec3d direction) {}

    /** @return the points of a machine whose controller is at {@code controller}, in the machine's order */
    static PointAt[] points(MultimeshMachine machine, MultimeshTurn turn, BlockPos controller) {
        return machine.points().stream()
                .map(point -> {
                    MultimeshPoint turned = point.turned(turn);
                    BlockPos cell = controller.add(turned.cell());
                    BlockPos place = turned.place();
                    Vec3d at = new Vec3d(
                            cell.getX() + place.getX() / 1024.0,
                            cell.getY() + place.getY() / 1024.0,
                            cell.getZ() + place.getZ() / 1024.0);
                    return new PointAt(turned.name(), at, new Vec3d(turned.toward()).normalize());
                })
                .toArray(PointAt[]::new);
    }

    static void tickPoints(MultiblockControllerBase controller, PointAt[] points) {
        if (points.length == 0 || !controller.isStructureFormed()) return;
        for (PointAt point : points) controller.tickMultimeshPoint(point.name, point.place, point.direction);
    }

    private boolean otherCasings() {
        for (Map.Entry<BlockPos, MultimeshCatalog.Casing> one : under.entrySet()) {
            MultimeshCatalog.Casing now = casingAt(one.getKey());
            if (now != one.getValue()) return true;
        }
        return false;
    }

    /** @return what the block at a position shows, {@link #NOTHING} where it has no casing to show */
    private MultimeshCatalog.Casing casingAt(BlockPos pos) {
        MultimeshCatalog.Casing casing = MultimeshCellModel.casingAt(controller.getWorld(), pos);
        return casing == null ? NOTHING : casing;
    }

    /**
     * The state groups of a machine that what is fitted allows, at their places around the controller.
     *
     * @param casingAt what the block shows that stands at an offset from the controller
     */
    static Still[] stills(
            MultimeshCatalog catalog,
            MultimeshMachine machine,
            MultimeshTurn turn,
            Map<String, String> fitted,
            Function<BlockPos, MultimeshCatalog.Casing> casingAt) {
        List<Still> stills = new ArrayList<>();
        for (MultimeshPlaced placed : machine.pieces()) {
            for (MultimeshCatalog.Group group : catalog.piece(placed.name()).states()) {
                if (!group.when().fits(fitted)) continue;
                BlockPos cell = group.cell().add(placed.shift());
                BlockPos at = turn.vector(cell);
                for (MultimeshCatalog.Part faces : group.parts()) {
                    if (faces.tank() != null) continue;
                    // in a body the casing is that of the block the face stands with
                    MultimeshCatalog.Casing casing = faces.casing() ? casingAt.apply(at) : NOTHING;
                    BlockPos light = turn.vector(cell.add(faces.lights().get(0)));
                    for (PartLayer layer : faces.casing() ? casingLayers(casing) : Set.of(faces.layer())) {
                        List<BakedQuad> quads = catalog.quads(faces, turn, casing, layer);
                        if (quads.isEmpty()) continue;
                        stills.add(new Still(
                                Mesh.of(quads, layer, group.when().states()), at.getX(), at.getY(), at.getZ(), light));
                    }
                }
            }
        }
        return stills.toArray(Still[]::new);
    }

    private void reportUnsent(MultimeshShown shown) {
        for (MultimeshAnimation.Part part : animation.parts()) {
            MultimeshDriver driver = part.part.motion().driver();
            if (driver.kind() != MultimeshDriver.Kind.VALUE || shown.knows(driver.name())) continue;
            if (UNSENT.add(hold.model() + " " + driver.name())) {
                GTLog.logger.warn(
                        "Multimesh {} has a value named {} that {} does not give; it stands at 0",
                        hold.model(),
                        driver.name(),
                        controller.metaTileEntityId);
            }
        }
        for (String tank : tanks) {
            if (shown.knowsTank(tank) || !UNSENT.add(hold.model() + " tank " + tank)) continue;
            GTLog.logger.warn(
                    "Multimesh {} has a tank named {} that {} does not give; it is empty",
                    hold.model(),
                    tank,
                    controller.metaTileEntityId);
        }
    }

    /** @return whether the controller draws anything of a machine; for one without, nothing is kept or done */
    static boolean draws(MultimeshMachine machine) {
        for (MultimeshPlaced placed : machine.pieces()) {
            for (MultimeshGroup group : placed.piece().body()) {
                if (group.stateGroup()) return true;
            }
        }
        return moves(machine);
    }

    /** @return whether a machine has a moving part */
    static boolean moves(MultimeshMachine machine) {
        for (MultimeshPlaced placed : machine.pieces()) {
            if (!placed.piece().moving().isEmpty()) return true;
        }
        return false;
    }

    private void place() {
        double[] held = animation == null ? null : animation.box();
        for (Still still : stills) {
            if (held == null) {
                double none = Double.POSITIVE_INFINITY;
                held = new double[] {none, none, none, -none, -none, -none};
            } else {
                held = held.clone();
            }
            int[] data = still.mesh.data;
            int[] shift = {still.x, still.y, still.z};
            for (int v = 0; v < data.length; v += STRIDE) {
                for (int k = 0; k < 3; k++) {
                    double at = Float.intBitsToFloat(data[v + k]) + shift[k];
                    held[k] = Math.min(held[k], at);
                    held[k + 3] = Math.max(held[k + 3], at);
                }
            }
        }
        if (held == null) {
            box = null;
            global = false;
            return;
        }
        BlockPos at = controller.getPos();
        global = false;
        for (int k = 0; k < 3; k++) global |= held[k] < -INSIDE || held[k + 3] > 1 + INSIDE;
        box = new AxisAlignedBB(
                at.getX() + Math.min(0, held[0]),
                at.getY() + Math.min(0, held[1]),
                at.getZ() + Math.min(0, held[2]),
                at.getX() + Math.max(1, held[3]),
                at.getY() + Math.max(1, held[4]),
                at.getZ() + Math.max(1, held[5]));
    }

    /**
     * @return what a casing renderer shows, nothing on any side for one without a look, so that only the faces that ask
     *         for the casing are left out; {@code null} while the looks are not baked
     */
    static MultimeshCatalog.@Nullable Casing casing(ICubeRenderer texture, LookState as) {
        LookCatalog.Baked looks = LookCatalog.baked();
        if (looks == null) return null;
        PartSelection selection = LookCatalog.selection(texture, as);
        if (selection == null) {
            if (WITHOUT_LOOK.add(texture.getClass())) {
                GTLog.logger.warn(
                        "The casing renderer {} has no baked look: the casing faces of moving parts are not drawn",
                        texture.getClass().getName());
            }
            return MultimeshCatalog.Casing.of(side -> List.of());
        }
        return MultimeshCatalog.Casing.of(side -> {
            List<MultimeshCatalog.Shown> shown = new ArrayList<>();
            for (int i = 0; i < selection.size(); i++) {
                int part = selection.part(i);
                PartLayer layer = looks.parts().get(part).layer();
                for (BakedQuad quad : looks.catalog().quads(part)) {
                    if (quad.getFace() != side) continue;
                    int lit = quad.getFormat() == DefaultVertexFormats.BLOCK
                            ? quad.getVertexData()[STRIDE - 1] >> 4 & 0xF
                            : 0;
                    shown.add(new MultimeshCatalog.Shown(
                            new MultimeshCatalog.Look(
                                    quad.getSprite(),
                                    layer,
                                    LookSink.PAINT_TINT,
                                    lit,
                                    quad.shouldApplyDiffuseLighting()),
                            MultimeshSpot.of(quad, side)));
                }
            }
            return shown;
        });
    }

    /** @return for each part and copy its quads, the same arrays for every copy of a part */
    static Mesh[][] meshes(
            MultimeshCatalog catalog,
            MultimeshAnimation animation,
            MultimeshTurn turn,
            MultimeshCatalog.Casing casing,
            Map<String, String> fitted,
            Function<String, @Nullable MultimeshFluid> tank) {
        Set<PartLayer> layers = casingLayers(casing);
        Map<String, Mesh[]> made = new HashMap<>();
        MultimeshAnimation.Part[] parts = animation.parts();
        Mesh[][] meshes = new Mesh[parts.length][];
        for (int i = 0; i < parts.length; i++) {
            MultimeshAnimation.Part part = parts[i];
            meshes[i] = made.computeIfAbsent(part.piece + "/" + part.number, key -> {
                List<Mesh> list = new ArrayList<>();
                for (MultimeshCatalog.Group group :
                        catalog.piece(part.piece).moving().get(part.number).groups()) {
                    MultimeshCondition when = group.when();
                    if (when != null && !when.fits(fitted)) continue;
                    for (MultimeshCatalog.Part faces : group.parts()) {
                        MultimeshFluid fluid = faces.tank() == null ? null : tank.apply(faces.tank());
                        // an empty tank shows none of its faces
                        if (faces.tank() != null && fluid == null) continue;
                        for (PartLayer layer : faces.casing() ? layers : Set.of(faces.layer())) {
                            List<BakedQuad> quads = fluid == null
                                    ? catalog.quads(faces, turn, casing, layer)
                                    : catalog.fluidQuads(faces, turn, fluid.casing(), layer);
                            if (quads.isEmpty()) continue;
                            Mesh mesh = Mesh.of(quads, layer, when == null ? null : when.states());
                            if (fluid != null) mesh.tint(fluid.colour(), fluid.light());
                            list.add(mesh);
                        }
                    }
                }
                return list.toArray(Mesh[]::new);
            });
        }
        return meshes;
    }

    private static Set<PartLayer> casingLayers(MultimeshCatalog.Casing casing) {
        Set<PartLayer> layers = new java.util.LinkedHashSet<>();
        for (EnumFacing side : EnumFacing.VALUES) {
            for (MultimeshCatalog.Look look : casing.on(side)) layers.add(look.layer());
        }
        return layers;
    }

    /** @return whether there is something to draw, for a machine that is formed */
    @Override
    public boolean moves() {
        return animation != null && controller.isStructureFormed();
    }

    /** @return whether it has faces for a render pass */
    @Override
    public boolean draws(int pass) {
        return pass >= 0 && pass < passes.length && passes[pass] && moves();
    }

    /** @return the box of the controller's cell and of every pose, or {@code null} while nothing moves */
    @Override
    public @Nullable AxisAlignedBB box() {
        return moves() ? box : null;
    }

    /** @return whether the parts leave the controller's cell, so that they are seen while the controller is not */
    @Override
    public boolean global() {
        return moves() && global;
    }

    @Override
    public double viewDistanceSquared() {
        return VIEW_DISTANCE * VIEW_DISTANCE;
    }

    /**
     * Adds the parts' quads to a buffer of the game's block format.
     *
     * @param x,y,z  where the controller's cell is in the buffer
     * @param pass   the render pass, or a negative number for both at once
     * @param direct whether large parts may be drawn at once instead
     */
    @Override
    public void render(
            BufferBuilder buffer, double x, double y, double z, float partialTicks, int pass, boolean direct) {
        if (!moves()) return;
        MultimeshAnimation moving = animation;
        for (Still still : stills) {
            Mesh mesh = still.mesh;
            if (pass >= 0 && mesh.pass != pass) continue;
            if (!mesh.shows(shownState)) continue;
            light.setPos(
                    controller.getPos().getX() + still.light.getX(),
                    controller.getPos().getY() + still.light.getY(),
                    controller.getPos().getZ() + still.light.getZ());
            add(
                    buffer,
                    mesh,
                    PLACE,
                    UPRIGHT,
                    still.x,
                    still.y,
                    still.z,
                    x,
                    y,
                    z,
                    controller.getWorld().getCombinedLight(light, 0),
                    controller.getPaintingColorForRendering());
        }
        moving.pose(partialTicks);
        World world = controller.getWorld();
        BlockPos at = controller.getPos();
        int paint = controller.getPaintingColorForRendering();
        MultimeshAnimation.Part[] parts = moving.parts();
        MultimeshBuffer uploaded = direct && pass == 0 && large != null && large.begin(shownState) ? large : null;
        try {
            for (int i = 0; i < parts.length; i++) {
                MultimeshAnimation.Part part = parts[i];
                if (!part.drawn()) continue;
                int lit = -1;
                for (int k = 0; k < meshes[i].length; k++) {
                    Mesh mesh = meshes[i][k];
                    if (pass >= 0 && mesh.pass != pass) continue;
                    if (!mesh.shows(shownState)) continue;
                    if (lit == -1) {
                        light.setPos(
                                at.getX() + (int) Math.floor(part.lightX),
                                at.getY() + (int) Math.floor(part.lightY),
                                at.getZ() + (int) Math.floor(part.lightZ));
                        lit = world.getCombinedLight(light, 0);
                    }
                    if (uploaded != null && uploaded.first[i][k] >= 0) {
                        uploaded.draw(i, k, part, x, y, z, lit, paint);
                        continue;
                    }
                    add(
                            buffer,
                            mesh,
                            part.matrix,
                            part.normals,
                            part.shiftX,
                            part.shiftY,
                            part.shiftZ,
                            x,
                            y,
                            z,
                            lit,
                            paint);
                }
            }
        } finally {
            if (uploaded != null) uploaded.end();
        }
    }

    private void add(
            BufferBuilder buffer,
            Mesh mesh,
            double[] m,
            double[] n,
            int shiftX,
            int shiftY,
            int shiftZ,
            double x,
            double y,
            double z,
            int lit,
            int paint) {
        int[] from = mesh.data;
        int[] to = scratch;
        for (int quad = 0; quad < mesh.painted.length; quad++) {
            float shade = 1;
            if (mesh.diffuse[quad]) {
                float a = mesh.normals[quad * 3], b = mesh.normals[quad * 3 + 1], c = mesh.normals[quad * 3 + 2];
                double nx = n[0] * a + n[1] * b + n[2] * c;
                double ny = n[3] * a + n[4] * b + n[5] * c;
                double nz = n[6] * a + n[7] * b + n[8] * c;
                double length = Math.sqrt(nx * nx + ny * ny + nz * nz);
                if (length > 0) {
                    shade = LightUtil.diffuseLight((float) (nx / length), (float) (ny / length), (float) (nz / length));
                }
            }
            float red = shade, green = shade, blue = shade;
            if (mesh.painted[quad]) {
                red *= (paint >> 16 & 0xFF) / 255F;
                green *= (paint >> 8 & 0xFF) / 255F;
                blue *= (paint & 0xFF) / 255F;
            }
            for (int v = 0; v < 4; v++) {
                int out = v * STRIDE;
                int in = quad * QUAD + out;
                double px = Float.intBitsToFloat(from[in]) + shiftX;
                double py = Float.intBitsToFloat(from[in + 1]) + shiftY;
                double pz = Float.intBitsToFloat(from[in + 2]) + shiftZ;
                to[out] = Float.floatToRawIntBits((float) (m[0] * px + m[1] * py + m[2] * pz + m[3] + x));
                to[out + 1] = Float.floatToRawIntBits((float) (m[4] * px + m[5] * py + m[6] * pz + m[7] + y));
                to[out + 2] = Float.floatToRawIntBits((float) (m[8] * px + m[9] * py + m[10] * pz + m[11] + z));
                // the bytes of a colour are red, green, blue and alpha, low first
                int colour = from[in + 3];
                to[out + 3] = colour & 0xFF000000
                        | (int) ((colour >> 16 & 0xFF) * blue) << 16
                        | (int) ((colour >> 8 & 0xFF) * green) << 8
                        | (int) ((colour & 0xFF) * red);
                to[out + 4] = from[in + 4];
                to[out + 5] = from[in + 5];
                // a face with a light of its own has at least that
                int own = from[in + 6];
                to[out + 6] = Math.max(own & 0xFFFF, lit & 0xFFFF) | Math.max(own >>> 16, lit >>> 16) << 16;
            }
            buffer.addVertexData(to);
        }
    }

    /**
     * The faces of a state group in one layer: where they stand and take their light from, counted from the
     * controller's cell.
     */
    record Still(Mesh mesh, int x, int y, int z, BlockPos light) {}

    /**
     * Quads of one layer that are drawn together.
     *
     * @param data    their vertices in the game's block format, the light being what a face has of its own
     * @param normals the way each faces
     * @param states  the states it is drawn in, or {@code null} for all
     */
    record Mesh(
            int pass,
            int[] data,
            float[] normals,
            boolean[] painted,
            boolean[] diffuse,
            @Nullable Set<MultimeshCondition.State> states) {

        boolean shows(MultimeshCondition.State state) {
            return states == null || states.contains(state);
        }

        static Mesh of(List<BakedQuad> quads, PartLayer layer, @Nullable Set<MultimeshCondition.State> states) {
            int count = quads.size();
            int[] data = new int[count * QUAD];
            float[] normals = new float[count * 3];
            boolean[] painted = new boolean[count];
            boolean[] diffuse = new boolean[count];
            for (int i = 0; i < count; i++) {
                BakedQuad quad = quads.get(i);
                if (quad.getFormat().getIntegerSize() != STRIDE) {
                    throw new IllegalStateException("a quad of the format " + quad.getFormat());
                }
                System.arraycopy(quad.getVertexData(), 0, data, i * QUAD, QUAD);
                if (quad.getFormat() != DefaultVertexFormats.BLOCK) {
                    // that word holds the normal here
                    for (int v = 0; v < 4; v++) data[i * QUAD + v * STRIDE + STRIDE - 1] = 0;
                }
                normal(data, i * QUAD, normals, i * 3);
                painted[i] = quad.getTintIndex() == LookSink.PAINT_TINT;
                diffuse[i] = quad.shouldApplyDiffuseLighting();
            }
            boolean translucent = layer instanceof PartLayer.Game game && game.layer() == GameLayer.TRANSLUCENT;
            return new Mesh(translucent ? 1 : 0, data, normals, painted, diffuse, states);
        }

        /** Multiplies the vertices' colours, and gives them at least this block light. */
        void tint(int argb, int light) {
            for (int v = 0; v < data.length; v += STRIDE) {
                // the bytes of a colour are red, green, blue and alpha, low first
                int colour = data[v + 3];
                data[v + 3] = (colour >>> 24) * (argb >>> 24) / 255 << 24
                        | (colour >> 16 & 0xFF) * (argb & 0xFF) / 255 << 16
                        | (colour >> 8 & 0xFF) * (argb >> 8 & 0xFF) / 255 << 8
                        | (colour & 0xFF) * (argb >> 16 & 0xFF) / 255;
                data[v + 6] = data[v + 6] & 0xFFFF0000 | Math.max(data[v + 6] & 0xFFFF, light << 4);
            }
        }

        /** The diagonals crossed, which points out of the face. */
        private static void normal(int[] data, int quad, float[] normals, int into) {
            float[] across = new float[6];
            for (int k = 0; k < 3; k++) {
                across[k] = Float.intBitsToFloat(data[quad + 2 * STRIDE + k]) - Float.intBitsToFloat(data[quad + k]);
                across[k + 3] = Float.intBitsToFloat(data[quad + 3 * STRIDE + k])
                        - Float.intBitsToFloat(data[quad + STRIDE + k]);
            }
            float x = across[1] * across[5] - across[2] * across[4];
            float y = across[2] * across[3] - across[0] * across[5];
            float z = across[0] * across[4] - across[1] * across[3];
            float length = (float) Math.sqrt(x * x + y * y + z * z);
            if (length == 0) return;
            normals[into] = x / length;
            normals[into + 1] = y / length;
            normals[into + 2] = z / length;
        }
    }
}
