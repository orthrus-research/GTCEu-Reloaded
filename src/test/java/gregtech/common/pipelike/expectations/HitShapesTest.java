package gregtech.common.pipelike.expectations;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.mojang.authlib.GameProfile;
import gregtech.api.block.hit.BlockHit;
import gregtech.api.block.hit.HitPart;
import gregtech.api.block.machines.BlockMachine;
import gregtech.api.cover.Cover;
import gregtech.api.cover.CoverDefinition;
import gregtech.api.items.toolitem.ToolClasses;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntityHolder;
import gregtech.api.metatileentity.interfaces.IGregTechTileEntity;
import gregtech.api.pipenet.block.BlockPipe;
import gregtech.api.unification.material.Materials;
import gregtech.api.util.GTUtility;
import gregtech.api.util.world.DummyWorld;
import gregtech.common.covers.CoverShutter;
import gregtech.common.metatileentities.MetaTileEntityClipboard;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * Which shape a click hits on a machine, a cover and a pipe with covers: what the shape is, its index in the written
 * order of the block's hit shapes, the face hit and the point, in the block's own coordinates. Rays that meet two
 * shapes at once pin which of them wins.
 */
class HitShapesTest {

    private static final BlockPos AT = new BlockPos(3, 64, -5);
    private static int ids;

    private final CurrentPipeBed bed = new CurrentPipeBed();

    @Test
    void aMachineIsHitOnItsBody() {
        machine(new Plain(id()));

        assertEquals("body 0 north (0.5 0.5 0)", towards(EnumFacing.NORTH, 0.5, 0.5));
        assertEquals("body 0 up (0.25 1 0.75)", towards(EnumFacing.UP, 0.25, 0.75));
    }

    @Test
    void aCoverOnAMachineIsHitOnItsPlate() {
        Plated holder = machine(new Plated(id(), 1.0 / 16.0));
        holder.fit(EnumFacing.WEST);
        holder.fit(EnumFacing.UP);

        // the body comes first and its face is where the plate's is: the body wins
        assertEquals("body 0 west (0 0.5 0.5)", towards(EnumFacing.WEST, 0.5, 0.5));
        assertEquals("body 0 up (0.5 1 0.5)", towards(EnumFacing.UP, 0.5, 0.5));
        // a face with no cover
        assertEquals("body 0 east (1 0.5 0.5)", towards(EnumFacing.EAST, 0.5, 0.5));
    }

    @Test
    void aCoverOnAPipeIsHitOnItsPlate() {
        pipeWithCovers();

        // middle 0, arms west 1 and east 2, plates down 3 and north 4
        assertEquals("cover north 4 north (0.5 0.5 0)", towards(EnumFacing.NORTH, 0.5, 0.5));
        assertEquals("cover down 3 down (0.5 0 0.5)", towards(EnumFacing.DOWN, 0.5, 0.5));
        // beside the pipe's middle, the plate still covers the whole face
        assertEquals("cover north 4 north (0.1 0.9 0)", towards(EnumFacing.NORTH, 0.1, 0.9));
    }

    @Test
    void aPipeIsHitOnItsMiddleAndArms() {
        pipeWithCovers();

        assertEquals("middle 0 up (0.5 0.75 0.5)", towards(EnumFacing.UP, 0.5, 0.5));
        assertEquals("middle 0 south (0.5 0.5 0.75)", towards(EnumFacing.SOUTH, 0.5, 0.5));
        assertEquals("arm east 2 east (1 0.5 0.5)", towards(EnumFacing.EAST, 0.5, 0.5));
        assertEquals("arm west 1 up (0.1 0.75 0.5)", towards(EnumFacing.UP, 0.1, 0.5));
        // past the pipe from the south, onto the back of the north plate
        assertEquals("cover north 4 south (0.1 0.9 0.0625)", towards(EnumFacing.SOUTH, 0.1, 0.9));
    }

    @Test
    void anArmUnderACoverWinsOverThePlate() {
        bed.fluidPipe(AT, 1);
        bed.fluidPipe(AT.west(), 1);
        bed.shutter(AT, EnumFacing.WEST);

        // the arm's end and the plate's face are in one plane: the arm comes first
        assertEquals("arm west 1 west (0 0.5 0.5)", towards(EnumFacing.WEST, 0.5, 0.5));
        assertEquals("cover west 2 west (0 0.9 0.1)", towards(EnumFacing.WEST, 0.9, 0.1));
    }

    @Test
    void aPlayerHoldingAPipesToolHitsTheWholeBlockFirst() {
        pipeWithCovers();
        EntityPlayer player = holding(ToolClasses.WRENCH);

        // grid 0, middle 1, arms 2 and 3, plates 4 and 5: the whole block's face is the plate's
        assertEquals("body 0 north (0.5 0.5 0)", lookingAt(player, EnumFacing.NORTH, 0.5, 0.5));
        assertEquals("body 0 south (0.5 0.5 1)", lookingAt(player, EnumFacing.SOUTH, 0.5, 0.5));
        assertEquals("body 0 east (1 0.5 0.5)", lookingAt(player, EnumFacing.EAST, 0.5, 0.5));
        // the same looks without the tool
        EntityPlayer bare = holding();
        assertEquals("cover north 4 north (0.5 0.5 0)", lookingAt(bare, EnumFacing.NORTH, 0.5, 0.5));
        assertEquals("middle 0 south (0.5 0.5 0.75)", lookingAt(bare, EnumFacing.SOUTH, 0.5, 0.5));
        assertEquals("arm east 2 east (1 0.5 0.5)", lookingAt(bare, EnumFacing.EAST, 0.5, 0.5));
    }

    @Test
    void aPipeInAFrameIsHitOnTheWholeBlock() {
        bed.fluidPipe(AT, 1);
        bed.pipeAt(AT).setFrameMaterial(Materials.Steel);

        assertEquals("body 0 north (0.5 0.5 0)", towards(EnumFacing.NORTH, 0.5, 0.5));
    }

    @Test
    void aClipboardIsHitOnItsBoard() {
        MetaTileEntityClipboard clipboard = new MetaTileEntityClipboard(GTUtility.gregtechId("hit_clipboard"));
        clipboard.setFrontFacing(EnumFacing.EAST);
        machine(clipboard);

        assertEquals("body 0 west (0.975 0.5 0.5)", towards(EnumFacing.WEST, 0.5, 0.5));
        assertEquals("miss", towards(EnumFacing.WEST, 0.5, 0.1));
    }

    @Test
    void aHexCableIsHitOnItsMiddle() {
        bed.hexCable(AT);
        bed.hexCable(AT.east());

        assertEquals("middle 0 east (1 0.5 0.5)", towards(EnumFacing.EAST, 0.5, 0.5));
        assertEquals("middle 0 north (0.5 0.5 0)", towards(EnumFacing.NORTH, 0.5, 0.5));
    }

    @Test
    void aHexCablesFlatArmStillCollides() {
        bed.hexCable(AT);
        bed.hexCable(AT.east());

        // the arm has no length, so a click passes it by, but an entity still collides with it as before
        List<AxisAlignedBB> boxes = new ArrayList<>();
        AxisAlignedBB everywhere = new AxisAlignedBB(AT).grow(2);
        block().addCollisionBoxToList(bed.world.getBlockState(AT), bed.world, AT, everywhere, boxes, null, false);
        assertEquals(
                List.of(
                        Block.FULL_BLOCK_AABB.offset(AT),
                        BlockPipe.getSideBounds(EnumFacing.EAST, 1f).offset(AT)),
                boxes);
    }

    /** The pipe at {@link #AT} between pipes to the west and the east, with covers on its north and lower faces. */
    private void pipeWithCovers() {
        bed.fluidPipe(AT, 1);
        bed.fluidPipe(AT.east(), 1);
        bed.fluidPipe(AT.west(), 1);
        bed.shutter(AT, EnumFacing.NORTH);
        bed.shutter(AT, EnumFacing.DOWN);
    }

    /**
     * Traces a ray from two blocks out from the face {@code face} of the block at {@link #AT} straight in, through the
     * point (u, v) of that face, as the server traces a block for a click without a player.
     */
    private String towards(EnumFacing face, double u, double v) {
        Vec3d onFace = onFace(face, u, v);
        Vec3d out = new Vec3d(face.getDirectionVec());
        Vec3d start = onFace.add(out.scale(2));
        Vec3d end = onFace.subtract(out.scale(2));
        Block block = block();
        return describe(block.collisionRayTrace(bed.world.getBlockState(AT), bed.world, AT, start, end));
    }

    /**
     * Stands {@code player} a block and a half out from the face {@code face} of the block at {@link #AT}, looking
     * straight in through the point (u, v) of that face, and traces what the server traces for that player's click.
     */
    private String lookingAt(EntityPlayer player, EnumFacing face, double u, double v) {
        Vec3d onFace = onFace(face, u, v);
        Vec3d eyes = onFace.add(new Vec3d(face.getDirectionVec()).scale(1.5));
        EnumFacing in = face.getOpposite();
        float yaw = in.getAxis().isHorizontal() ? in.getHorizontalAngle() : 0;
        float pitch = in == EnumFacing.DOWN ? 90 : in == EnumFacing.UP ? -90 : 0;
        player.setLocationAndAngles(eyes.x, eyes.y - player.getEyeHeight(), eyes.z, yaw, pitch);
        // the look follows the head, which a new player turns at random
        player.rotationYawHead = yaw;
        Block block = block();
        return describe(((BlockPipe<?, ?>) block).traceClick(player, AT, bed.world));
    }

    /** The block at {@link #AT}: the test world holds a machine's tile under another block's state. */
    private Block block() {
        return machineBlock != null ? machineBlock : bed.world.getBlockState(AT).getBlock();
    }

    /** The point (u, v) of a face of the block at {@link #AT}, in world coordinates. */
    private static Vec3d onFace(EnumFacing face, double u, double v) {
        double x, y, z;
        switch (face.getAxis()) {
            case X -> {
                x = face.getAxisDirection() == EnumFacing.AxisDirection.POSITIVE ? 1 : 0;
                y = u;
                z = v;
            }
            case Y -> {
                y = face.getAxisDirection() == EnumFacing.AxisDirection.POSITIVE ? 1 : 0;
                x = u;
                z = v;
            }
            default -> {
                z = face.getAxisDirection() == EnumFacing.AxisDirection.POSITIVE ? 1 : 0;
                x = u;
                y = v;
            }
        }
        return new Vec3d(AT.getX() + x, AT.getY() + y, AT.getZ() + z);
    }

    /** What was hit, its index among the block's hit shapes, the face and the point in the block's coordinates. */
    private static String describe(@Nullable RayTraceResult result) {
        return describe(BlockHit.of(result));
    }

    private static String describe(@Nullable BlockHit hit) {
        if (hit == null) return "miss";
        String part = switch (hit.part()) {
            case HitPart.Body body -> "body";
            case HitPart.Cover cover -> "cover " + cover.side().getName();
            case HitPart.PipeArm arm -> "arm " + arm.side().getName();
            case HitPart.PipeMiddle middle -> "middle";
            default -> hit.part().getClass().getSimpleName();
        };
        Vec3d point = hit.localPoint();
        return part + " " + hit.index() + " " + hit.face().getName() + " (" + number(point.x) + " " + number(point.y)
                + " " + number(point.z) + ")";
    }

    private @Nullable BlockMachine machineBlock;

    /** A coordinate to nine places, without trailing zeros. */
    private static String number(double value) {
        String text = String.format(Locale.ROOT, "%.9f", value + 0.0);
        text = text.replaceAll("0+$", "");
        return text.endsWith(".") ? text.substring(0, text.length() - 1) : text;
    }

    /** A player holding a tool of these classes in the main hand. */
    private EntityPlayer holding(String... toolClasses) {
        Item tool = new Item() {

            @Override
            public @NotNull Set<String> getToolClasses(@NotNull ItemStack stack) {
                return Set.of(toolClasses);
            }
        };
        EntityPlayer player = new EntityPlayer(DummyWorld.INSTANCE, new GameProfile(new UUID(0, 9), "hit_test")) {

            @Override
            public boolean isSpectator() {
                return false;
            }

            @Override
            public boolean isCreative() {
                return false;
            }
        };
        player.setHeldItem(EnumHand.MAIN_HAND, new ItemStack(tool));
        return player;
    }

    private <M extends MetaTileEntity> M machine(M machine) {
        MetaTileEntityHolder holder = new MetaTileEntityHolder() {

            {
                setRawMetaTileEntity(machine);
            }
        };
        bed.world.put(AT, holder, Blocks.STONE.getDefaultState());
        machineBlock = new BlockMachine();
        return machine;
    }

    private static String id() {
        return "hit_machine_" + ids++;
    }

    /** A machine of no particular kind. */
    private static class Plain extends MetaTileEntity {

        Plain(String id) {
            super(GTUtility.gregtechId(id));
        }

        @Override
        public MetaTileEntity createMetaTileEntity(IGregTechTileEntity tileEntity) {
            return new Plain(metaTileEntityId.getPath());
        }
    }

    /** A machine whose covers stand out from its faces on plates. */
    private static final class Plated extends Plain {

        private final double plate;
        private final Map<EnumFacing, Cover> covers = new EnumMap<>(EnumFacing.class);

        Plated(String id, double plate) {
            super(id);
            this.plate = plate;
        }

        void fit(EnumFacing side) {
            CoverDefinition definition =
                    new CoverDefinition(GTUtility.gregtechId(id()), CoverShutter::new, ItemStack.EMPTY);
            covers.put(side, definition.createCover(this, side));
        }

        @Override
        public double getCoverPlateThickness() {
            return plate;
        }

        @Override
        public @Nullable Cover getCoverAtSide(@NotNull EnumFacing side) {
            return covers.get(side);
        }
    }
}
