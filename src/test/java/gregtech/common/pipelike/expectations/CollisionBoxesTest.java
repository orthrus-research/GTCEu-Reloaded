package gregtech.common.pipelike.expectations;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.authlib.GameProfile;
import gregtech.api.block.machines.BlockMachine;
import gregtech.api.cover.Cover;
import gregtech.api.cover.CoverDefinition;
import gregtech.api.items.toolitem.ToolClasses;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntityHolder;
import gregtech.api.metatileentity.interfaces.IGregTechTileEntity;
import gregtech.api.unification.material.Materials;
import gregtech.api.util.GTUtility;
import gregtech.api.util.world.DummyWorld;
import gregtech.common.covers.CoverShutter;
import gregtech.common.metatileentities.MetaTileEntityClipboard;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * The boxes an entity collides with at a machine, a cover holder and a pipe of each kind with covers: the boxes, their
 * order, and which of them an entity's box meets. Every box is given in numbers here, so that a change to how they are
 * made cannot move one unseen.
 */
class CollisionBoxesTest {

    private static final BlockPos AT = new BlockPos(3, 64, -5);
    private static final AxisAlignedBB EVERYWHERE = new AxisAlignedBB(-1.0E6, -1.0E6, -1.0E6, 1.0E6, 1.0E6, 1.0E6);
    private static int ids;

    private final CurrentPipeBed bed = new CurrentPipeBed();

    @Test
    void aMachineIsAWholeBlock() {
        MetaTileEntity machine = machine(new Plain(id()));

        assertBoxes(List.of(box(0, 0, 0, 1, 1, 1)), machineBoxes(EVERYWHERE));
        for (EnumFacing side : EnumFacing.VALUES) assertTrue(machine.canPlaceCoverOnSide(side), side.getName());
    }

    @Test
    void aClipboardIsAThinBoardAgainstTheFaceItHangsOn() {
        MetaTileEntityClipboard clipboard = new MetaTileEntityClipboard(GTUtility.gregtechId("collision_clipboard"));
        clipboard.setFrontFacing(EnumFacing.EAST);
        machine(clipboard);

        assertBoxes(List.of(box(15.6 / 16.0, 0, 2.75 / 16.0, 1, 1, 13.25 / 16.0)), machineBoxes(EVERYWHERE));
        // a box beside the board meets nothing
        assertBoxes(List.of(), machineBoxes(at(0.1, 0.1, 0.1, 0.5, 0.5, 0.5)));
        // a clipboard takes no covers at all
        for (EnumFacing side : EnumFacing.VALUES) assertFalse(clipboard.canPlaceCoverOnSide(side), side.getName());
    }

    @Test
    void aCoverHolderAddsAPlateForEachCoverInTheOrderOfTheFaces() {
        Plated holder = new Plated(id(), 1.0 / 16.0);
        machine(holder);
        holder.fit(EnumFacing.WEST);
        holder.fit(EnumFacing.UP);

        assertBoxes(
                List.of(box(0, 0, 0, 1, 1, 1), box(0, 1 - 1.0 / 16.0, 0, 1, 1, 1), box(0, 0, 0, 1.0 / 16.0, 1, 1)),
                machineBoxes(EVERYWHERE));
        // a plate on any face of a whole block would meet the block, so no cover goes on
        for (EnumFacing side : EnumFacing.VALUES) assertFalse(holder.canPlaceCoverOnSide(side), side.getName());
    }

    @Test
    void aFluidPipeWithCovers() {
        bed.fluidPipe(AT, 1);
        bed.fluidPipe(AT.east(), 1);
        bed.fluidPipe(AT.west(), 1);
        assertPipeWithCovers(0.25, 0.75, 1.0 / 16.0);
    }

    @Test
    void aQuadrupleFluidPipeWithCoversHasThinnerPlates() {
        bed.fluidPipe(AT, 4);
        bed.fluidPipe(AT.east(), 4);
        bed.fluidPipe(AT.west(), 4);
        // the arithmetic of the pipe's thickness, 0.95 as a float, as the pipe does it
        float min = (1.0f - 0.95f) / 2.0f;
        float max = min + 0.95f;
        assertPipeWithCovers(min, max, (1.0 - 0.95f) / 2);
    }

    @Test
    void anItemPipeWithCovers() {
        bed.itemPipe(AT, 1, 1);
        bed.itemPipe(AT.east(), 1, 1);
        bed.itemPipe(AT.west(), 1, 1);
        assertPipeWithCovers(0.25, 0.75, 1.0 / 16.0);
    }

    @Test
    void aCableWithCovers() {
        bed.cable(AT, 32, 1, 1);
        bed.cable(AT.east(), 32, 1, 1);
        bed.cable(AT.west(), 32, 1, 1);
        assertPipeWithCovers(0.375, 0.625, 1.0 / 16.0);
    }

    @Test
    void aWireWithCovers() {
        bed.wire(AT, 32, 1, 2);
        bed.wire(AT.east(), 32, 1, 2);
        bed.wire(AT.west(), 32, 1, 2);
        assertPipeWithCovers(0.4375, 0.5625, 1.0 / 16.0);
    }

    @Test
    void aLaserPipeWithCovers() {
        bed.laserPipe(AT);
        bed.laserPipe(AT.east());
        bed.laserPipe(AT.west());
        assertPipeWithCovers(0.3125, 0.6875, 1.0 / 16.0);
    }

    @Test
    void anOpticalPipeWithCovers() {
        bed.opticalPipe(AT);
        bed.opticalPipe(AT.east());
        bed.opticalPipe(AT.west());
        assertPipeWithCovers(0.3125, 0.6875, 1.0 / 16.0);
    }

    @Test
    void aBarePipeIsItsMiddleAndTheArmsItJoinsBy() {
        bed.cable(AT, 32, 1, 1);
        bed.cable(AT.west(), 32, 1, 1);
        bed.cable(AT.down(), 32, 1, 1);

        assertBoxes(
                List.of(
                        box(0.375, 0.375, 0.375, 0.625, 0.625, 0.625),
                        box(0.375, 0, 0.375, 0.625, 0.375, 0.625),
                        box(0, 0.375, 0.375, 0.375, 0.625, 0.625)),
                pipeBoxes(EVERYWHERE));
    }

    @Test
    void aPipeInAFrameIsTheFrame() {
        bed.fluidPipe(AT, 1);
        bed.fluidPipe(AT.east(), 1);
        bed.shutter(AT, EnumFacing.NORTH);
        bed.pipeAt(AT).setFrameMaterial(Materials.Steel);

        assertBoxes(List.of(box(0.05, 0, 0.05, 0.95, 1, 0.95)), pipeBoxes(EVERYWHERE));
        assertBoxes(List.of(), pipeBoxes(at(0, 0, 0, 0.04, 1, 1)));
    }

    /**
     * The pipe at {@link #AT} runs between pipes of its own kind to the west and the east, and gets covers on its north
     * and lower faces. Its boxes are its middle, its arms in the order of the faces, then the plates of its
     * covers in the order of the faces.
     */
    private void assertPipeWithCovers(double min, double max, double plate) {
        bed.shutter(AT, EnumFacing.NORTH);
        bed.shutter(AT, EnumFacing.DOWN);

        assertBoxes(
                List.of(
                        box(min, min, min, max, max, max),
                        box(0, min, min, min, max, max),
                        box(max, min, min, 1, max, max),
                        box(0, 0, 0, 1, plate, 1),
                        box(0, 0, 0, 1, 1, plate)),
                pipeBoxes(EVERYWHERE));
        // an entity's box at the east end of the pipe meets the arm that way alone
        double mid = (min + max) / 2;
        assertBoxes(
                List.of(box(max, min, min, 1, max, max)),
                pipeBoxes(at(0.99, mid, mid, 1.5, mid + 1.0E-3, mid + 1.0E-3)));
        // one beside the pipe meets the plate of the north cover alone
        assertBoxes(List.of(box(0, 0, 0, 1, 1, plate)), pipeBoxes(at(0.01, 0.99, 0.0, 0.02, 1.5, plate / 2)));
    }

    @Test
    void aPlayerHoldingAPipesToolCollidesWithTheWholeBlockFirst() {
        bed.fluidPipe(AT, 1);
        bed.fluidPipe(AT.east(), 1);
        bed.fluidPipe(AT.west(), 1);
        bed.shutter(AT, EnumFacing.NORTH);
        bed.shutter(AT, EnumFacing.DOWN);
        List<AxisAlignedBB> pipe = List.of(
                box(0.25, 0.25, 0.25, 0.75, 0.75, 0.75),
                box(0, 0.25, 0.25, 0.25, 0.75, 0.75),
                box(0.75, 0.25, 0.25, 1, 0.75, 0.75),
                box(0, 0, 0, 1, 1.0 / 16.0, 1),
                box(0, 0, 0, 1, 1, 1.0 / 16.0));
        List<AxisAlignedBB> withGrid = new ArrayList<>();
        withGrid.add(box(0, 0, 0, 1, 1, 1));
        withGrid.addAll(pipe);

        assertBoxes(withGrid, pipeBoxes(EVERYWHERE, holding(ToolClasses.WRENCH)));
        // a fluid pipe's grid shows for a wrench, not for a cable's tool
        assertBoxes(pipe, pipeBoxes(EVERYWHERE, holding(ToolClasses.WIRE_CUTTER)));
        assertBoxes(pipe, pipeBoxes(EVERYWHERE, holding()));
    }

    private List<AxisAlignedBB> pipeBoxes(AxisAlignedBB entityBox) {
        return pipeBoxes(entityBox, null);
    }

    private List<AxisAlignedBB> pipeBoxes(AxisAlignedBB entityBox, @Nullable Entity entity) {
        Block block = bed.world.getBlockState(AT).getBlock();
        return boxes(block, entityBox, entity);
    }

    /** A player holding a tool of these classes in the main hand. */
    private static EntityPlayer holding(String... toolClasses) {
        Item tool = new Item() {

            @Override
            public @NotNull Set<String> getToolClasses(@NotNull ItemStack stack) {
                return Set.of(toolClasses);
            }
        };
        EntityPlayer player = new EntityPlayer(DummyWorld.INSTANCE, new GameProfile(new UUID(0, 7), "collision_test")) {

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

    private List<AxisAlignedBB> machineBoxes(AxisAlignedBB entityBox) {
        return boxes(new BlockMachine(), entityBox, null);
    }

    private List<AxisAlignedBB> boxes(Block block, AxisAlignedBB entityBox, @Nullable Entity entity) {
        List<AxisAlignedBB> boxes = new ArrayList<>();
        block.addCollisionBoxToList(bed.world.getBlockState(AT), bed.world, AT, entityBox, boxes, entity, false);
        return boxes;
    }

    private <M extends MetaTileEntity> M machine(M machine) {
        MetaTileEntityHolder holder = new MetaTileEntityHolder() {

            {
                setRawMetaTileEntity(machine);
            }
        };
        bed.world.put(AT, holder, Blocks.STONE.getDefaultState());
        return machine;
    }

    /** A box of a block at {@link #AT}, in the block's own coordinates. */
    private static AxisAlignedBB box(double x1, double y1, double z1, double x2, double y2, double z2) {
        return new AxisAlignedBB(x1, y1, z1, x2, y2, z2).offset(AT);
    }

    /** An entity's box, in the coordinates of the block at {@link #AT}. */
    private static AxisAlignedBB at(double x1, double y1, double z1, double x2, double y2, double z2) {
        return box(x1, y1, z1, x2, y2, z2);
    }

    private static void assertBoxes(List<AxisAlignedBB> expected, List<AxisAlignedBB> actual) {
        assertEquals(describe(expected), describe(actual));
    }

    /** The exact numbers of each box, in order: {@link AxisAlignedBB#equals} would treat -0.0 and 0.0 apart. */
    private static String describe(List<AxisAlignedBB> boxes) {
        StringBuilder text = new StringBuilder();
        for (AxisAlignedBB box : boxes) {
            text.append(String.format(
                            "[%s %s %s | %s %s %s]",
                            box.minX + 0.0,
                            box.minY + 0.0,
                            box.minZ + 0.0,
                            box.maxX + 0.0,
                            box.maxY + 0.0,
                            box.maxZ + 0.0))
                    .append('\n');
        }
        return text.toString();
    }

    private static String id() {
        return "collision_machine_" + ids++;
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
