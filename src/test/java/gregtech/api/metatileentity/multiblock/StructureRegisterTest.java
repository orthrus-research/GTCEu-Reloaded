package gregtech.api.metatileentity.multiblock;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.GameStateExtension;
import gregtech.api.metatileentity.MetaTileEntityHolder;
import gregtech.api.metatileentity.interfaces.IGregTechTileEntity;
import gregtech.api.pattern.PatternTakenError;
import gregtech.api.util.BlockInfo;
import gregtech.common.metatileentities.MetaTileEntities;
import gregtech.common.metatileentities.multi.electric.MetaTileEntityCleanroom;
import gregtech.common.metatileentities.multi.electric.MetaTileEntityResearchStation;
import gregtech.common.metatileentities.multi.multiblockpart.MetaTileEntityObjectHolder;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BiConsumer;
import java.util.stream.Stream;
import java.util.zip.GZIPOutputStream;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.util.Constants.NBT;
import net.minecraftforge.event.world.ChunkEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

@ExtendWith(GameStateExtension.class)
class StructureRegisterTest {

    private static final BlockPos AT = new BlockPos(5, 64, 5);
    /** A controller with one block behind it, which may repeat. */
    private static final String[][] LINE = {{"X"}, {"S"}};

    @TempDir
    Path directory;

    private StructureTestWorld world;
    private final List<String> heard = new ArrayList<>();

    @AfterEach
    void modelsOn() {
        MultimeshUse.setOnServer(true);
    }

    @BeforeEach
    void open() {
        world = new StructureTestWorld(directory);
        listen();
    }

    @Test
    void aMachineThatFormsIsRecorded() {
        TestMultiblock machine = line(AT, 4);
        build(AT, EnumFacing.NORTH, 3);
        machine.modelled = true;
        machine.fitted.put("left", "coil");
        machine.fitted.put("right", "");
        machine.fitted.put("", "coil");
        machine.fitted.put("top", null);
        machine.checkStructurePattern();

        assertTrue(machine.isStructureFormed());
        StructureRecord record = register().get(AT);
        assertNotNull(record);
        assertEquals(1, record.id());
        assertEquals(EnumFacing.NORTH, record.front());
        assertEquals(EnumFacing.NORTH, record.up());
        assertFalse(record.mirrored());
        assertEquals(3, record.count());
        assertEquals("gregtech:multimesh/test", record.model());
        assertEquals("{left=coil}", record.fitted().toString());
        assertOwns(record, AT, behind(AT, 1), behind(AT, 2), behind(AT, 3));
        assertEquals(List.of(record), register().inCube(StructureRecord.cubeOf(AT)));
        assertEquals(List.of("added 1"), heard);

        machine.checkStructurePattern();
        assertEquals(List.of("added 1"), heard, "a check that finds nothing new says nothing");
    }

    @Test
    void aMachineWithoutAModelIsRecordedAndEmptyAndFreeCellsAreNot() {
        // a controller, iron behind it, then a cell that takes anything, then a cell that must be empty
        TestMultiblock machine = TestMultiblock.place(
                world,
                AT,
                EnumFacing.NORTH,
                1,
                new String[] {"#"},
                new String[] {" "},
                new String[] {"X"},
                new String[] {"S"});
        build(AT, EnumFacing.NORTH, 1);
        world.put(behind(AT, 2), Blocks.GOLD_BLOCK.getDefaultState());
        machine.checkStructurePattern();

        assertTrue(machine.isStructureFormed());
        assertEquals("", register().get(AT).model());
        assertOwns(register().get(AT), AT, behind(AT, 1));
    }

    @Test
    void aChangedCountOrComponentKeepsTheId() {
        TestMultiblock machine = line(AT, 4);
        build(AT, EnumFacing.NORTH, 2);
        machine.checkStructurePattern();

        build(AT, EnumFacing.NORTH, 3);
        machine.structurePattern.clearCache();
        machine.checkStructurePattern();
        assertEquals(3, register().get(AT).count());
        assertTrue(register().get(AT).owns(behind(AT, 3)));

        machine.fitted.put("left", "coil");
        machine.checkStructurePattern();
        assertEquals("coil", register().get(AT).fitted().get("left"));
        assertEquals(1, register().get(AT).id());
        assertEquals(List.of("added 1", "replaced 1", "replaced 1"), heard);
    }

    @Test
    void aFlipKeepsTheId() {
        TestMultiblock machine =
                TestMultiblock.place(world, AT, EnumFacing.NORTH, 1, new String[] {"X "}, new String[] {"SY"});
        machine.flips = true;
        build(AT, EnumFacing.NORTH, 1);
        world.put(AT.west(), Blocks.GOLD_BLOCK.getDefaultState());
        machine.checkStructurePattern();
        assertTrue(machine.isStructureFormed());
        assertFalse(register().get(AT).mirrored());

        world.put(AT.west(), Blocks.AIR.getDefaultState());
        world.put(AT.east(), Blocks.GOLD_BLOCK.getDefaultState());
        machine.checkStructurePattern();

        assertTrue(machine.isStructureFormed());
        assertTrue(register().get(AT).mirrored());
        assertEquals(1, register().get(AT).id());
        assertOwns(register().get(AT), AT, AT.east(), behind(AT, 1));
        assertFalse(heard.contains("removed 1"));
    }

    @Test
    void aFailedCheckWithEverythingLoadedRemoves() {
        TestMultiblock machine = line(AT, 1);
        build(AT, EnumFacing.NORTH, 1);
        machine.checkStructurePattern();
        world.put(behind(AT, 1), Blocks.AIR.getDefaultState());
        machine.checkStructurePattern();

        assertFalse(machine.isStructureFormed());
        assertNull(register().get(AT));
        assertEquals(List.of("added 1", "removed 1"), heard);
    }

    @Test
    void aMachineWithAPartOfItNotLoadedIsKept() {
        // the second block behind the controller is in the next cube
        BlockPos pos = new BlockPos(5, 64, 14);
        EnumFacing front = EnumFacing.NORTH;
        TestMultiblock machine =
                TestMultiblock.place(world, pos, front, 1, new String[] {"X"}, new String[] {"X"}, new String[] {"S"});
        build(pos, front, 2);
        machine.checkStructurePattern();
        assertEquals(2, register().get(pos).cells().size());

        world.unloaded.add(StructureRecord.cubeOf(behind(pos, 2)));
        machine.checkStructurePattern();
        assertNotNull(register().get(pos), "kept when the unloaded part cannot be looked at");

        // a block that is loaded is broken: the check fails for sure, but not all of the machine can be seen
        world.put(behind(pos, 1), Blocks.AIR.getDefaultState());
        machine.structurePattern.clearCache();
        machine.checkStructurePattern();
        assertFalse(machine.isStructureFormed());
        assertNotNull(register().get(pos));

        world.unloaded.clear();
        machine.checkStructurePattern();
        assertNull(register().get(pos));
    }

    /** Two machines that share a block were recorded with models off, and models are back on. */
    private List<TestMultiblock> sharingAcrossCubes() {
        MultimeshUse.setOnServer(false);
        across().forEach(MultiblockControllerBase::checkStructurePattern);
        restart();
        MultimeshUse.setOnServer(true);
        restart();
        heard.clear();
        return across();
    }

    /** The second one's controller and the shared block are in one cube, and its last block is in the next. */
    private List<TestMultiblock> across() {
        BlockPos pos = new BlockPos(5, 64, 14);
        TestMultiblock second = TestMultiblock.place(
                world, pos, EnumFacing.NORTH, 1, new String[] {"X"}, new String[] {"X"}, new String[] {"S"});
        TestMultiblock first = TestMultiblock.place(world, pos.south().east(), EnumFacing.EAST, 1, LINE);
        build(pos, EnumFacing.NORTH, 2);
        first.modelled = true;
        second.modelled = true;
        return List.of(first, second);
    }

    @Test
    void aRefusedMachineWhoseRecordIsKeptIsGoneForWhoListens() {
        List<TestMultiblock> machines = sharingAcrossCubes();
        TestMultiblock first = machines.get(0);
        TestMultiblock second = machines.get(1);
        BlockPos cube = StructureRecord.cubeOf(second.getPos());
        BlockPos far = StructureRecord.cubeOf(behind(second.getPos(), 2));
        StructureRecord kept = register().get(second.getPos());
        assertEquals(2, register().standingInCube(cube).size(), "nobody has looked at them yet");
        first.checkStructurePattern();

        world.unloaded.add(far);
        second.checkStructurePattern();
        second.checkStructurePattern();
        assertFalse(second.isStructureFormed());
        assertSame(kept, register().get(second.getPos()));
        assertEquals(2, register().inCube(cube).size(), "it still owns its blocks");
        assertEquals(List.of(register().get(first.getPos())), register().standingInCube(cube));
        assertEquals(List.of(), register().standingInCube(far));
        assertEquals(List.of("removed 2"), heard, "once");

        // all of it is loaded: the record goes too, and whoever was told so is not told again
        world.unloaded.clear();
        second.checkStructurePattern();
        assertNull(register().get(second.getPos()));
        assertEquals(List.of("removed 2"), heard);

        first.onRemoval();
        second.checkStructurePattern();
        assertTrue(second.isStructureFormed());
        assertEquals(List.of("removed 2", "removed 1", "added 3"), heard);
    }

    @Test
    void aRefusedMachineThatFormsOnItsKeptRecordIsBackForWhoListens() {
        List<TestMultiblock> machines = sharingAcrossCubes();
        TestMultiblock second = machines.get(1);
        BlockPos far = StructureRecord.cubeOf(behind(second.getPos(), 2));
        machines.get(0).checkStructurePattern();
        world.unloaded.add(far);
        second.checkStructurePattern();
        StructureRecord kept = register().get(second.getPos());

        machines.get(0).onRemoval();
        world.unloaded.clear();
        heard.clear();
        second.checkStructurePattern();
        assertTrue(second.isStructureFormed());
        assertSame(kept, register().get(second.getPos()), "nothing about it is new");
        assertEquals(List.of(kept), register().standingInCube(far));
        assertEquals(List.of("added 2"), heard);

        // and with something new about it, it comes back as it is now, not as a change of what is not there
        world.unloaded.add(far);
        second.refused = true;
        second.checkStructurePattern();
        assertFalse(second.isStructureFormed());
        world.unloaded.clear();
        second.refused = false;
        second.fitted.put("left", "coil");
        heard.clear();
        second.checkStructurePattern();
        assertTrue(second.isStructureFormed());
        assertEquals(List.of("added 2"), heard);
        assertEquals("{left=coil}", register().get(second.getPos()).fitted().toString());
    }

    @Test
    void aMachineThatCannotBeLookedAtAndSharesNothingIsStillToldOf() {
        TestMultiblock second = sharingAcrossCubes().get(1);
        world.unloaded.add(StructureRecord.cubeOf(behind(second.getPos(), 2)));
        register().remove(second.getPos().south().east());
        heard.clear();
        second.checkStructurePattern();
        assertFalse(second.isStructureFormed());
        assertEquals(List.of(), heard);

        MultimeshUse.setOnServer(false);
        restart();
        List<TestMultiblock> machines = across();
        machines.forEach(MultiblockControllerBase::checkStructurePattern);
        heard.clear();
        machines.get(1).checkStructurePattern();
        assertEquals(List.of(), heard, "nothing is taken with models off");
    }

    @Test
    void aRefusalIsNotSaved() {
        List<TestMultiblock> machines = sharingAcrossCubes();
        machines.get(0).checkStructurePattern();
        world.unloaded.add(StructureRecord.cubeOf(behind(machines.get(1).getPos(), 2)));
        NBTTagCompound before = register().writeToNBT(new NBTTagCompound());
        register().setDirty(false);
        machines.get(1).checkStructurePattern();
        assertEquals(List.of("removed 2"), heard);
        assertFalse(register().isDirty());
        assertEquals(before, register().writeToNBT(new NBTTagCompound()));

        restart();
        assertEquals(
                2,
                register()
                        .standingInCube(StructureRecord.cubeOf(machines.get(1).getPos()))
                        .size());
    }

    @Test
    void aRefusedMachineThatIsTakenAwayIsNotToldOfAgain() {
        List<TestMultiblock> machines = sharingAcrossCubes();
        machines.get(0).checkStructurePattern();
        world.unloaded.add(StructureRecord.cubeOf(behind(machines.get(1).getPos(), 2)));
        machines.get(1).checkStructurePattern();
        machines.get(1).onRemoval();
        assertNull(register().get(machines.get(1).getPos()));
        assertEquals(List.of("removed 2"), heard);
    }

    @Test
    void aRemovedControllerIsForgottenWhetherFormedOrNot() {
        TestMultiblock machine = line(AT, 1);
        build(AT, EnumFacing.NORTH, 1);
        machine.checkStructurePattern();
        machine.onRemoval();
        assertNull(register().get(AT));

        TestMultiblock again = line(AT, 1);
        again.checkStructurePattern();
        world.restart();
        // placed anew, and removed before it was ever checked
        line(AT, 1).onRemoval();
        assertNull(register().get(AT));
    }

    @Test
    void theRegisterIsReadAfterARestartAndTheControllerConfirmsIt() {
        TestMultiblock machine = line(AT, 4);
        build(AT, EnumFacing.NORTH, 2);
        machine.modelled = true;
        machine.fitted.put("left", "coil");
        machine.checkStructurePattern();
        StructureRecord saved = register().get(AT);

        restart();
        StructureRecord read = register().get(AT);
        assertNotSame(saved, read);
        assertTrue(read.sameAs(saved));
        assertEquals(saved.id(), read.id());

        heard.clear();
        TestMultiblock loaded = line(AT, 4);
        loaded.modelled = true;
        loaded.fitted.put("left", "coil");
        loaded.checkStructurePattern();
        assertTrue(loaded.isStructureFormed());
        assertEquals(List.of(), heard);

        build(new BlockPos(9, 64, 5), EnumFacing.NORTH, 1);
        TestMultiblock other = line(new BlockPos(9, 64, 5), 1);
        other.checkStructurePattern();
        assertEquals(2, register().get(new BlockPos(9, 64, 5)).id(), "ids go on counting");
    }

    @Test
    void aControllerThatLoadsOntoABrokenStructureRemovesItsRecord() {
        TestMultiblock machine = line(AT, 1);
        build(AT, EnumFacing.NORTH, 1);
        machine.checkStructurePattern();
        restart();

        // broken while the controller is not loaded: the record stays until it is looked at
        world.tiles.clear();
        world.put(behind(AT, 1), Blocks.AIR.getDefaultState());
        restart();
        assertNotNull(register().get(AT));

        line(AT, 1).checkStructurePattern();
        assertNull(register().get(AT));
    }

    @Test
    void aCubeThatLoadsWithoutTheControllerForgetsIt() {
        TestMultiblock machine = line(AT, 1);
        build(AT, EnumFacing.NORTH, 1);
        machine.checkStructurePattern();

        register().cubeLoaded(0, 4, 0, world.tiles::get);
        register().cubeLoaded(0, 3, 0, pos -> null);
        assertNotNull(register().get(AT), "kept: the controller stands, or the cube is another");

        register().cubeLoaded(0, 4, 0, pos -> new MetaTileEntityHolder());
        assertNull(register().get(AT));
    }

    @Test
    void aColumnThatLoadsWithoutTheControllerForgetsIt() {
        TestMultiblock machine = line(AT, 1);
        build(AT, EnumFacing.NORTH, 1);
        machine.checkStructurePattern();

        gregtech.common.LoadedBorderEvents.onChunkLoad(new ChunkEvent.Load(new Chunk(world, 0, 0)));
        assertNull(register().get(AT));
    }

    @ParameterizedTest
    @CsvSource({
        "false, false, false", "false, true, false", "true, false, false", "true, true, false",
        "false, false, true", "false, true, true", "true, false, true", "true, true, true"
    })
    void aBlockIsTakenWhereEitherMachineHasAModel(boolean firstModel, boolean secondModel, boolean reversed) {
        // two machines that face each other, two blocks apart, with the block between them for both
        BlockPos shared = behind(AT, 1);
        BlockPos opposite = behind(AT, 2);
        TestMultiblock north = line(AT, 1);
        TestMultiblock south = TestMultiblock.place(world, opposite, EnumFacing.SOUTH, 1, LINE);
        world.put(shared, Blocks.IRON_BLOCK.getDefaultState());
        TestMultiblock first = reversed ? south : north;
        TestMultiblock second = reversed ? north : south;
        first.modelled = firstModel;
        second.modelled = secondModel;

        first.checkStructurePattern();
        second.checkStructurePattern();
        second.checkStructurePattern();
        assertTrue(first.isStructureFormed());

        if (!firstModel && !secondModel) {
            assertTrue(second.isStructureFormed());
            assertEquals(2, register().inCube(StructureRecord.cubeOf(shared)).size());
            assertNull(second.structurePattern.getError());
            return;
        }
        assertFalse(second.isStructureFormed());
        assertNull(register().get(second.getPos()));
        assertInstanceOf(PatternTakenError.class, second.structurePattern.getError());
        assertEquals(shared, second.structurePattern.getError().getPos());
        assertNotNull(((PatternTakenError) second.structurePattern.getError()).getErrorInfo());
        first.checkStructurePattern();
        assertTrue(first.isStructureFormed(), "the earlier one is left alone");

        first.onRemoval();
        second.checkStructurePattern();
        assertTrue(second.isStructureFormed(), "it forms once the cell is free");
        assertNull(second.structurePattern.getError());
        assertTrue(register().get(second.getPos()).owns(shared));
    }

    /** @return two machines with models that face each other, with the one block between them for both */
    private List<TestMultiblock> facing() {
        world.put(behind(AT, 1), Blocks.IRON_BLOCK.getDefaultState());
        TestMultiblock north = line(AT, 1);
        TestMultiblock south = TestMultiblock.place(world, behind(AT, 2), EnumFacing.SOUTH, 1, LINE);
        north.modelled = true;
        south.modelled = true;
        return List.of(north, south);
    }

    @Test
    void withModelsOffMachinesShareAndTheRecordsKeepTheModels() {
        List<TestMultiblock> machines = facing();
        machines.forEach(MultiblockControllerBase::checkStructurePattern);
        assertFalse(machines.get(1).isStructureFormed(), "refused with models on");
        assertFalse(machines.get(1).structurePattern.getError() == null);

        MultimeshUse.setOnServer(false);
        restart();
        heard.clear();
        machines = facing();
        machines.forEach(MultiblockControllerBase::checkStructurePattern);
        machines.forEach(MultiblockControllerBase::checkStructurePattern);
        for (TestMultiblock machine : machines) {
            assertTrue(machine.isStructureFormed());
            assertNull(machine.structurePattern.getError());
            assertFalse(machine.usesMultimesh());
            assertNotNull(machine.getMultimesh(), "what the machine names is its own");
            assertEquals(
                    "gregtech:multimesh/test", register().get(machine.getPos()).model());
        }
        assertEquals(List.of("added 2"), heard, "the first one's record is as it was");
    }

    @ParameterizedTest
    @CsvSource({"false", "true"})
    void withModelsBackTheOneRecordedFirstKeepsTheSharedBlock(boolean earlierFirst) {
        MultimeshUse.setOnServer(false);
        facing().forEach(MultiblockControllerBase::checkStructurePattern);
        restart();
        assertEquals(2, register().inCube(StructureRecord.cubeOf(AT)).size());

        MultimeshUse.setOnServer(true);
        restart();
        List<TestMultiblock> machines = facing();
        TestMultiblock first = machines.get(0);
        TestMultiblock second = machines.get(1);
        if (earlierFirst) first.checkStructurePattern();
        second.checkStructurePattern();
        first.checkStructurePattern();
        assertTrue(first.isStructureFormed());
        assertTrue(first.usesMultimesh());
        assertFalse(second.isStructureFormed());
        assertInstanceOf(PatternTakenError.class, second.structurePattern.getError());
        assertEquals(1, register().get(AT).id());
        assertNull(register().get(second.getPos()));
        assertEquals(Blocks.IRON_BLOCK, world.getBlockState(behind(AT, 1)).getBlock());

        // off once more, both are back
        MultimeshUse.setOnServer(false);
        restart();
        machines = facing();
        machines.forEach(MultiblockControllerBase::checkStructurePattern);
        machines.forEach(machine -> assertTrue(machine.isStructureFormed()));
    }

    @Test
    void theFirstMachineKeepsTheSharedBlockThoughItIsNotLoadedAsModelsReturn() {
        // the two controllers are in different cubes, with the block between them in the second one's
        BlockPos pos = new BlockPos(5, 64, 15);
        world.put(behind(pos, 1), Blocks.IRON_BLOCK.getDefaultState());
        MultimeshUse.setOnServer(false);
        for (TestMultiblock machine : List.of(line(pos, 1), opposite(pos))) {
            machine.modelled = true;
            machine.checkStructurePattern();
            assertTrue(machine.isStructureFormed());
        }
        MultimeshUse.setOnServer(true);
        restart();

        world.unloaded.add(StructureRecord.cubeOf(pos));
        TestMultiblock second = opposite(pos);
        second.modelled = true;
        second.checkStructurePattern();
        assertFalse(second.isStructureFormed());
        assertInstanceOf(PatternTakenError.class, second.structurePattern.getError());

        world.unloaded.clear();
        TestMultiblock first = line(pos, 1);
        first.modelled = true;
        first.checkStructurePattern();
        second.checkStructurePattern();
        assertTrue(first.isStructureFormed());
        assertFalse(second.isStructureFormed());

        first.onRemoval();
        second.checkStructurePattern();
        assertTrue(second.isStructureFormed());
    }

    private TestMultiblock opposite(BlockPos pos) {
        return TestMultiblock.place(world, behind(pos, 2), EnumFacing.SOUTH, 1, LINE);
    }

    private static final int[][] ORDERS = {{0, 1, 2}, {0, 2, 1}, {1, 0, 2}, {1, 2, 0}, {2, 0, 1}, {2, 1, 0}};

    static Stream<Arguments> ordersOfARow() {
        return Arrays.stream(ORDERS)
                .flatMap(recorded -> Arrays.stream(ORDERS).map(checked -> Arguments.of(recorded, checked)));
    }

    /** @return three machines with models in a row, where the one in the middle shares a block with each other one */
    private List<TestMultiblock> row() {
        String[][] middle = {{"X X"}, {" S "}};
        BlockPos left = AT.add(-1, 0, 1), right = AT.add(1, 0, 1);
        world.put(left, Blocks.IRON_BLOCK.getDefaultState());
        world.put(right, Blocks.IRON_BLOCK.getDefaultState());
        List<TestMultiblock> row = List.of(
                TestMultiblock.place(world, left.south(), EnumFacing.SOUTH, 1, LINE),
                TestMultiblock.place(world, AT, EnumFacing.NORTH, 1, middle),
                TestMultiblock.place(world, right.south(), EnumFacing.SOUTH, 1, LINE));
        row.forEach(machine -> machine.modelled = true);
        return row;
    }

    @ParameterizedTest
    @MethodSource("ordersOfARow")
    void aRowOfThreeSettlesInAnyOrder(int[] recorded, int[] checked) {
        MultimeshUse.setOnServer(false);
        List<TestMultiblock> row = row();
        for (int i : recorded) row.get(i).checkStructurePattern();
        row.forEach(machine -> assertTrue(machine.isStructureFormed()));

        MultimeshUse.setOnServer(true);
        restart();
        row = row();
        for (int round = 0; round < 3; round++) {
            for (int i : checked) row.get(i).checkStructurePattern();
        }
        // the middle one stands alone where it was the first, and gives way to both where it was not
        boolean middle = recorded[0] == 1;
        assertEquals(!middle, row.get(0).isStructureFormed());
        assertEquals(middle, row.get(1).isStructureFormed());
        assertEquals(!middle, row.get(2).isStructureFormed());
        for (TestMultiblock machine : row) {
            assertEquals(machine.isStructureFormed(), register().get(machine.getPos()) != null);
        }

        MultimeshUse.setOnServer(false);
        restart();
        row = row();
        for (int i : checked) row.get(i).checkStructurePattern();
        row.forEach(machine -> assertTrue(machine.isStructureFormed()));
    }

    @Test
    void theThirdOfARowWaitsForTheSecondToLoad() {
        // the second one's controller is in another cube than the block it shares with the third
        BlockPos first = new BlockPos(5, 64, 15);
        MultimeshUse.setOnServer(false);
        List<TestMultiblock> chain = chain(first);
        for (int round = 0; round < 2; round++) chain.forEach(MultiblockControllerBase::checkStructurePattern);
        chain.forEach(machine -> assertTrue(machine.isStructureFormed()));
        MultimeshUse.setOnServer(true);
        restart();
        chain = chain(first);
        TestMultiblock second = chain.get(1), third = chain.get(2);

        world.unloaded.add(StructureRecord.cubeOf(second.getPos()));
        third.checkStructurePattern();
        assertFalse(third.isStructureFormed());
        assertInstanceOf(PatternTakenError.class, third.structurePattern.getError());
        world.unloaded.clear();
        chain.forEach(MultiblockControllerBase::checkStructurePattern);
        assertTrue(chain.get(0).isStructureFormed());
        assertFalse(second.isStructureFormed());
        assertTrue(third.isStructureFormed(), "the second has given its block up");
    }

    /** @return three machines with models, of which the second shares a block with the first and one with the third */
    private List<TestMultiblock> chain(BlockPos pos) {
        // from north to south: the first, its block, the second's row of blocks and the third
        TestMultiblock first = line(pos.north(2), 1);
        TestMultiblock second =
                TestMultiblock.place(world, pos.east(), EnumFacing.EAST, 1, new String[] {"XXX"}, new String[] {" S "});
        TestMultiblock third = TestMultiblock.place(world, pos.south(2), EnumFacing.SOUTH, 1, LINE);
        for (int z = -1; z <= 1; z++) world.put(pos.south(z), Blocks.IRON_BLOCK.getDefaultState());
        List<TestMultiblock> chain = List.of(first, second, third);
        chain.forEach(machine -> machine.modelled = true);
        return chain;
    }

    @ParameterizedTest
    @CsvSource({"false", "true"})
    void aTakenCellStaysTakenAfterARestartWhicheverIsCheckedFirst(boolean earlierFirst) {
        BlockPos opposite = behind(AT, 2);
        TestMultiblock first = line(AT, 1);
        TestMultiblock second = TestMultiblock.place(world, opposite, EnumFacing.SOUTH, 1, LINE);
        world.put(behind(AT, 1), Blocks.IRON_BLOCK.getDefaultState());
        first.modelled = true;
        first.checkStructurePattern();
        restart();

        TestMultiblock early = line(AT, 1);
        early.modelled = true;
        TestMultiblock late = TestMultiblock.place(world, opposite, EnumFacing.SOUTH, 1, LINE);
        if (earlierFirst) early.checkStructurePattern();
        late.checkStructurePattern();
        early.checkStructurePattern();
        assertFalse(late.isStructureFormed());
        assertTrue(early.isStructureFormed());
    }

    @Test
    void aMachineThatIsNotLoadedKeepsItsBlocksFromAnother() {
        // the two controllers are in different cubes, with the block between them in the second one's
        BlockPos pos = new BlockPos(5, 64, 15);
        TestMultiblock first = line(pos, 1);
        first.modelled = true;
        world.put(behind(pos, 1), Blocks.IRON_BLOCK.getDefaultState());
        first.checkStructurePattern();
        restart();

        world.unloaded.add(StructureRecord.cubeOf(pos));
        TestMultiblock second = TestMultiblock.place(world, behind(pos, 2), EnumFacing.SOUTH, 1, LINE);
        second.checkStructurePattern();
        assertFalse(second.isStructureFormed());
        assertInstanceOf(PatternTakenError.class, second.structurePattern.getError());
        assertNotNull(register().get(pos));
    }

    @Test
    void aStructureThatGrowsIsSeenToWithoutBeingToldTo() {
        TestMultiblock machine = line(AT, 6);
        build(AT, EnumFacing.NORTH, 1);
        machine.checkStructurePattern();
        for (int length = 2; length <= 6; length++) {
            build(AT, EnumFacing.NORTH, length);
            machine.checkStructurePattern();
            assertEquals(length, register().get(AT).count());
            assertTrue(register().get(AT).owns(behind(AT, length)));
        }
    }

    @Test
    void aMachineThatRefusesWhileItFormsIsNotRecorded() {
        TestMultiblock machine = line(AT, 1);
        build(AT, EnumFacing.NORTH, 1);
        machine.checkStructurePattern();
        restart();

        TestMultiblock loaded = line(AT, 1);
        loaded.refusesInForm = true;
        loaded.checkStructurePattern();
        loaded.checkStructurePattern();
        assertFalse(loaded.isStructureFormed());
        assertNull(register().get(AT));
    }

    @Test
    void aMachineWhoseOwnConditionFailsIsNotRecorded() {
        TestMultiblock machine = line(AT, 1);
        build(AT, EnumFacing.NORTH, 1);
        machine.refused = true;
        machine.checkStructurePattern();
        assertFalse(machine.isStructureFormed());
        assertEquals(List.of(), heard);

        machine.refused = false;
        machine.checkStructurePattern();
        assertTrue(machine.isStructureFormed());
        machine.refused = true;
        machine.checkStructurePattern();
        assertFalse(machine.isStructureFormed());
        assertNull(register().get(AT));
        assertEquals(List.of("added 1", "removed 1"), heard);
    }

    @Test
    void anotherMachineInThePlaceOfARecordedOneIsNew() {
        TestMultiblock machine = line(AT, 1);
        build(AT, EnumFacing.NORTH, 1);
        machine.modelled = true;
        machine.checkStructurePattern();
        assertEquals("gregtech:structure_test", register().get(AT).machine());
        restart();
        assertEquals("gregtech:structure_test", register().get(AT).machine());

        heard.clear();
        TestMultiblock other = TestMultiblock.place("structure_other", world, AT, EnumFacing.NORTH, 1, LINE);
        other.checkStructurePattern();
        assertTrue(other.isStructureFormed(), "the old record does not stand in its way");
        assertEquals(2, register().get(AT).id());
        assertEquals("gregtech:structure_other", register().get(AT).machine());
        assertEquals(List.of("removed 1", "added 2"), heard);

        register().cubeLoaded(0, 4, 0, world.tiles::get);
        assertNotNull(register().get(AT));
        TestMultiblock.place("structure_test", world, AT, EnumFacing.NORTH, 1, LINE);
        register().cubeLoaded(0, 4, 0, world.tiles::get);
        assertNull(register().get(AT));
    }

    @ParameterizedTest
    @EnumSource(Bad.class)
    void aFileWithABadValueIsKeptBesideTheNewOne(Bad bad) throws IOException {
        NBTTagCompound data = savedLine();
        bad.spoil(data, data.getTagList("records", NBT.TAG_COMPOUND).getCompoundTagAt(0));
        byte[] written = write(data);
        restart();

        assertTrue(register().all().isEmpty());
        assertTrue(register().inCube(StructureRecord.cubeOf(AT)).isEmpty());
        assertArrayEquals(written, Files.readAllBytes(kept("")));
    }

    @ParameterizedTest
    @CsvSource({"false", "true"})
    void theNextIdIsAboveEveryIdInUse(boolean missing) throws IOException {
        NBTTagCompound data = savedLine();
        if (missing) data.removeTag("nextId");
        else data.setLong("nextId", 0);
        write(data);
        restart();

        BlockPos pos = AT.east(3);
        build(pos, EnumFacing.NORTH, 1);
        line(pos, 1).checkStructurePattern();
        assertEquals(1, register().get(AT).id());
        assertEquals(2, register().get(pos).id());
        assertFalse(Files.exists(kept("")));
    }

    enum Bad {
        HUGE_COUNT((data, record) -> record.getIntArray("cubes")[3] = Integer.MAX_VALUE),
        NO_COUNT((data, record) -> record.getIntArray("cubes")[3] = 0),
        NEGATIVE_COUNT((data, record) -> record.getIntArray("cubes")[3] = -1),
        COUNT_BESIDE_THE_CELLS((data, record) -> record.getIntArray("cubes")[3] = 3),
        CUBES_CUT_SHORT((data, record) -> record.setIntArray("cubes", new int[] {0, 4, 0})),
        CUBE_TWICE((data, record) -> record.setIntArray("cubes", new int[] {0, 4, 0, 1, 0, 4, 0, 1})),
        CELLS_UNSORTED((data, record) -> record.setByteArray("cells", new byte[] {0, 2, 0, 1})),
        CELL_TWICE((data, record) -> record.setByteArray("cells", new byte[] {0, 1, 0, 1})),
        CELL_OUTSIDE_THE_CUBE((data, record) -> record.setByteArray("cells", new byte[] {0, 1, 16, 0})),
        SHORT_CONTROLLER((data, record) -> record.setIntArray("controller", new int[] {1, 2})),
        NO_RECORDS((data, record) -> data.removeTag("records")),
        RECORDS_OF_ANOTHER_TYPE((data, record) -> data.setString("records", "x")),
        RECORDS_LIST_OF_ANOTHER_TYPE((data, record) -> {
            NBTTagList list = new NBTTagList();
            list.appendTag(new NBTTagString("x"));
            data.setTag("records", list);
        }),
        ONE_ID_TWICE((data, record) -> {
            NBTTagCompound second = record.copy();
            second.setIntArray("controller", new int[] {100, 64, 100});
            data.getTagList("records", NBT.TAG_COMPOUND).appendTag(second);
        }),
        ONE_CONTROLLER_TWICE((data, record) -> {
            NBTTagCompound second = record.copy();
            second.setLong("id", 7);
            data.getTagList("records", NBT.TAG_COMPOUND).appendTag(second);
        });

        private final BiConsumer<NBTTagCompound, NBTTagCompound> change;

        Bad(BiConsumer<NBTTagCompound, NBTTagCompound> change) {
            this.change = change;
        }

        void spoil(NBTTagCompound data, NBTTagCompound record) {
            change.accept(data, record);
        }
    }

    /** @return the saved data of one machine of two blocks */
    private NBTTagCompound savedLine() {
        recordOne();
        NBTTagCompound data = register().writeToNBT(new NBTTagCompound());
        world.restart();
        return data;
    }

    @ParameterizedTest
    @CsvSource({
        "false, true, false", "false, false, true", "false, true, true",
        "true, true, false", "true, false, true", "true, true, true"
    })
    void aMachineThatGrowsIntoAnothersBlocksComesApart(boolean growerFirst, boolean growerModel, boolean otherModel) {
        // the block two behind the grower is also the one behind the other, which faces it
        BlockPos shared = behind(AT, 2);
        BlockPos far = behind(AT, 3);
        TestMultiblock grower = line(AT, 2);
        TestMultiblock other = TestMultiblock.place(world, far, EnumFacing.SOUTH, 1, LINE);
        grower.modelled = growerModel;
        other.modelled = otherModel;
        build(AT, EnumFacing.NORTH, 1);
        if (growerFirst) grower.checkStructurePattern();
        world.put(shared, Blocks.IRON_BLOCK.getDefaultState());
        other.checkStructurePattern();
        if (!growerFirst) {
            // it forms while the block it can grow into is not there
            world.put(shared, Blocks.AIR.getDefaultState());
            grower.checkStructurePattern();
            world.put(shared, Blocks.IRON_BLOCK.getDefaultState());
        }
        assertTrue(grower.isStructureFormed());
        assertTrue(other.isStructureFormed());

        grower.checkStructurePattern();
        grower.checkStructurePattern();
        assertFalse(grower.isStructureFormed());
        assertNull(register().get(AT), "its old blocks are free with it");
        assertInstanceOf(PatternTakenError.class, grower.structurePattern.getError());
        assertEquals(shared, grower.structurePattern.getError().getPos());
        other.checkStructurePattern();
        assertTrue(other.isStructureFormed());
        assertTrue(register().get(far).owns(shared));

        // without the block, it needs it no longer
        other.onRemoval();
        world.put(shared, Blocks.AIR.getDefaultState());
        grower.checkStructurePattern();
        assertTrue(grower.isStructureFormed());
        assertNull(grower.structurePattern.getError());
        assertOwns(register().get(AT), AT, behind(AT, 1));
    }

    @Test
    void machinesWithoutModelsGrowIntoEachOther() {
        TestMultiblock grower = line(AT, 2);
        TestMultiblock other = TestMultiblock.place(world, behind(AT, 3), EnumFacing.SOUTH, 1, LINE);
        build(AT, EnumFacing.NORTH, 1);
        grower.checkStructurePattern();
        world.put(behind(AT, 2), Blocks.IRON_BLOCK.getDefaultState());
        other.checkStructurePattern();
        grower.checkStructurePattern();

        assertTrue(grower.isStructureFormed());
        assertTrue(other.isStructureFormed());
        assertTrue(register().get(AT).owns(behind(AT, 2)));
    }

    @Test
    void aRefusedMachineFormsAgainOnceTheBlockIsNoLongerNeeded() {
        BlockPos shared = behind(AT, 1);
        TestMultiblock first = line(AT, 1);
        TestMultiblock second = TestMultiblock.place(world, behind(AT, 2), EnumFacing.SOUTH, 1, LINE);
        world.put(shared, Blocks.IRON_BLOCK.getDefaultState());
        first.modelled = true;
        first.checkStructurePattern();
        second.checkStructurePattern();
        assertFalse(second.isStructureFormed());

        world.put(shared, Blocks.AIR.getDefaultState());
        first.checkStructurePattern();
        assertNull(register().get(AT));
        world.put(shared, Blocks.IRON_BLOCK.getDefaultState());
        second.checkStructurePattern();
        assertTrue(second.isStructureFormed());
        assertTrue(register().get(second.getPos()).owns(shared));
    }

    @ParameterizedTest
    @CsvSource({
        "false, true, false", "false, false, true", "false, true, true",
        "true, true, false", "true, false, true", "true, true, true"
    })
    void whereBothRecordsOwnABlockTheOneRecordedFirstKeepsIt(
            boolean lowerFirst, boolean lowerModel, boolean higherModel) {
        // without models the two share; then one or both of them get a model
        BlockPos shared = behind(AT, 1);
        BlockPos opposite = behind(AT, 2);
        world.put(shared, Blocks.IRON_BLOCK.getDefaultState());
        line(AT, 1).checkStructurePattern();
        TestMultiblock.place(world, opposite, EnumFacing.SOUTH, 1, LINE).checkStructurePattern();
        assertEquals(2, register().inCube(StructureRecord.cubeOf(shared)).size());

        for (int start = 0; start < 2; start++) {
            restart();
            TestMultiblock lower = line(AT, 1);
            TestMultiblock higher = TestMultiblock.place(world, opposite, EnumFacing.SOUTH, 1, LINE);
            lower.modelled = lowerModel;
            higher.modelled = higherModel;
            TestMultiblock one = lowerFirst ? lower : higher;
            TestMultiblock two = lowerFirst ? higher : lower;
            for (int check = 0; check < 3; check++) {
                one.checkStructurePattern();
                two.checkStructurePattern();
                assertTrue(lower.isStructureFormed());
                // one that was checked before the other had its model is told, and finds out at its next check
                if (check > 0) assertFalse(higher.isStructureFormed());
            }
            assertTrue(register().get(AT).owns(shared));
            assertNull(register().get(opposite));
        }
    }

    @ParameterizedTest
    @CsvSource({"false, false", "false, true", "true, false", "true, true"})
    void aMachineThatGainsAModelWhileRunningEndsTheSharing(boolean laterGains, boolean laterFirst) {
        BlockPos shared = behind(AT, 1);
        BlockPos opposite = behind(AT, 2);
        world.put(shared, Blocks.IRON_BLOCK.getDefaultState());
        TestMultiblock earlier = line(AT, 1);
        earlier.checkStructurePattern();
        TestMultiblock later = TestMultiblock.place(world, opposite, EnumFacing.SOUTH, 1, LINE);
        later.checkStructurePattern();
        assertTrue(later.isStructureFormed());

        (laterGains ? later : earlier).modelled = true;
        for (int check = 0; check < 3; check++) {
            (laterFirst ? later : earlier).checkStructurePattern();
            (laterFirst ? earlier : later).checkStructurePattern();
        }

        assertTrue(earlier.isStructureFormed());
        assertTrue(register().get(AT).owns(shared));
        assertFalse(later.isStructureFormed());
        assertNull(register().get(opposite));
    }

    @Test
    void aFileWhoseCopyFailsInAnyWayIsNotSavedOver() throws IOException {
        world.restart();
        Path file = directory.resolve("gregtech.structures.dat");
        byte[] bytes = {1, 2, 3, 4};
        Files.write(file, bytes);
        // not restart(), which opens the register
        world.restart();
        world.copyFailure = new OutOfMemoryError("no copy");
        assertThrows(OutOfMemoryError.class, () -> StructureRegister.get(world));

        world.copyFailure = null;
        recordOne();
        world.restart();

        assertArrayEquals(bytes, Files.readAllBytes(file));
        assertFalse(Files.exists(kept("")));
    }

    @Test
    void aFileWithADamagedLengthIsKeptBesideTheNewOne() throws IOException {
        // a file that asks for the longest array there can be, which no memory holds
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(bytes))) {
            out.writeByte(NBT.TAG_COMPOUND);
            out.writeUTF("");
            out.writeByte(NBT.TAG_BYTE_ARRAY);
            out.writeUTF("cells");
            out.writeInt(Integer.MAX_VALUE);
        }
        world.restart();
        Path file = directory.resolve("gregtech.structures.dat");
        Files.write(file, bytes.toByteArray());
        restart();

        assertTrue(register().all().isEmpty());
        assertArrayEquals(bytes.toByteArray(), Files.readAllBytes(kept("")));
        recordOne();
        restart();
        assertNotNull(register().get(AT), "the new register is saved");
    }

    @Test
    void aCleanroomOwnsNothingThatStandsInside() {
        BlockInfo[][][] blocks =
                MetaTileEntities.CLEANROOM.getMatchingShapes().get(0).getBlocks();
        BlockPos base = new BlockPos(32, 64, 32);
        List<BlockPos> empty = new ArrayList<>();
        for (int x = 1; x < blocks.length - 1; x++) {
            for (int y = 1; y < blocks[x].length - 1; y++) {
                for (int z = 1; z < blocks[x][y].length - 1; z++) {
                    BlockInfo block = blocks[x][y][z];
                    if (block == null || block.getBlockState().getBlock() == Blocks.AIR) empty.add(base.add(x, y, z));
                }
            }
        }
        MetaTileEntityCleanroom cleanroom = stand(blocks, base, MetaTileEntityCleanroom.class);
        assertFalse(empty.isEmpty());
        BlockPos inside = empty.get(0);
        BlockPos behindIt = inside.south();
        assertTrue(empty.contains(behindIt));
        world.put(behindIt, Blocks.IRON_BLOCK.getDefaultState());
        cleanroom.checkStructurePattern();

        assertTrue(cleanroom.isStructureFormed());
        StructureRecord record = register().get(cleanroom.getPos());
        assertTrue(record.owns(cleanroom.getPos()));
        assertFalse(record.owns(inside));
        assertFalse(record.owns(behindIt));

        // a machine with a model forms in the room, on a block the room has too
        TestMultiblock machine = line(inside, 1);
        machine.modelled = true;
        machine.checkStructurePattern();
        assertTrue(machine.isStructureFormed());
        assertTrue(register().get(inside).owns(behindIt));
    }

    @Test
    void aResearchStationWithItsHolderTurnedAwayIsNotRecorded() {
        BlockInfo[][][] blocks =
                MetaTileEntities.RESEARCH_STATION.getMatchingShapes().get(0).getBlocks();
        MetaTileEntityResearchStation station =
                stand(blocks, new BlockPos(32, 64, 32), MetaTileEntityResearchStation.class);
        MetaTileEntityObjectHolder holder = world.tiles.values().stream()
                .map(tile -> ((IGregTechTileEntity) tile).getMetaTileEntity())
                .filter(MetaTileEntityObjectHolder.class::isInstance)
                .map(MetaTileEntityObjectHolder.class::cast)
                .findFirst()
                .orElseThrow();
        EnumFacing right = holder.getFrontFacing();

        holder.setFrontFacing(right.rotateY());
        station.checkStructurePattern();
        assertFalse(station.isStructureFormed());
        assertNull(register().get(station.getPos()));
        assertEquals(List.of(), heard);

        holder.setFrontFacing(right);
        station.checkStructurePattern();
        assertTrue(station.isStructureFormed());
        assertNotNull(register().get(station.getPos()));

        // turning the holder has the station look again at once
        holder.setFrontFacing(right.rotateY());
        station.checkStructurePattern();
        assertFalse(station.isStructureFormed());
        assertNull(register().get(station.getPos()));
    }

    /** Puts the blocks of a shape in the world, and returns its controller. */
    private <T extends MultiblockControllerBase> T stand(BlockInfo[][][] blocks, BlockPos base, Class<T> type) {
        T controller = null;
        for (int x = 0; x < blocks.length; x++) {
            for (int y = 0; y < blocks[x].length; y++) {
                for (int z = 0; z < blocks[x][y].length; z++) {
                    BlockInfo block = blocks[x][y][z];
                    if (block == null || block.getBlockState().getBlock() == Blocks.AIR) continue;
                    block.apply(world, base.add(x, y, z));
                    if (block.getTileEntity() instanceof MetaTileEntityHolder holder
                            && type.isInstance(holder.getMetaTileEntity())) {
                        controller = type.cast(holder.getMetaTileEntity());
                    }
                }
            }
        }
        assertNotNull(controller);
        return controller;
    }

    @ParameterizedTest
    @CsvSource({"5, 64, 5", "-20, -40, -33", "-1, 15, -1", "4095, 255, -4096"})
    void positionsAreKeptInEveryCube(int x, int y, int z) {
        BlockPos pos = new BlockPos(x, y, z);
        TestMultiblock machine = line(pos, 20);
        build(pos, EnumFacing.NORTH, 20);
        machine.checkStructurePattern();
        assertTrue(machine.isStructureFormed());
        restart();

        StructureRecord record = register().get(pos);
        Set<BlockPos> expected = new TreeSet<>();
        for (int i = 0; i <= 20; i++) expected.add(behind(pos, i));
        assertEquals(expected, owned(record));
        for (BlockPos cell : expected) {
            assertTrue(register().inCube(StructureRecord.cubeOf(cell)).contains(record));
        }
    }

    @Test
    void eachDimensionHasItsOwnFile() {
        StructureTestWorld nether = new StructureTestWorld(directory, -1);
        TestMultiblock machine = TestMultiblock.place(nether, AT, EnumFacing.NORTH, 1, LINE);
        nether.put(behind(AT, 1), Blocks.IRON_BLOCK.getDefaultState());
        machine.checkStructurePattern();
        nether.restart();

        assertTrue(Files.exists(directory.resolve("gregtech.structures.-1.dat")));
        assertFalse(Files.exists(directory.resolve("gregtech.structures.dat")));
    }

    @Test
    void aMissingFileStartsEmptyAndLeavesNothingBeside() throws IOException {
        assertTrue(register().all().isEmpty());
        world.restart();
        try (var files = Files.list(directory)) {
            assertEquals(
                    0,
                    files.filter(file -> file.getFileName().toString().startsWith("gregtech"))
                            .count());
        }
    }

    @Test
    void aBrokenFileIsKeptBesideTheNewOne() throws IOException {
        Path file = directory.resolve("gregtech.structures.dat");
        Files.write(file, new byte[] {1, 2, 3, 4});
        restart();
        assertTrue(register().all().isEmpty());
        assertArrayEquals(new byte[] {1, 2, 3, 4}, Files.readAllBytes(kept("")));

        recordOne();
        world.restart();
        assertArrayEquals(new byte[] {1, 2, 3, 4}, Files.readAllBytes(kept("")));
        assertEquals(1, register().all().size());
    }

    @Test
    void aNewerFileIsKeptBesideTheNewOne() throws IOException {
        byte[] newer = writeVersion(StructureRegister.VERSION + 1);
        restart();
        assertTrue(register().all().isEmpty());
        assertArrayEquals(newer, Files.readAllBytes(kept("")));
        world.restart();
        assertArrayEquals(newer, Files.readAllBytes(directory.resolve("gregtech.structures.dat")), "not yet saved");

        recordOne();
        world.restart();
        assertArrayEquals(newer, Files.readAllBytes(kept("")));

        // another newer file later does not take the place of the first copy
        byte[] newest = writeVersion(StructureRegister.VERSION + 2);
        restart();
        register();
        assertArrayEquals(newer, Files.readAllBytes(kept("")));
        assertArrayEquals(newest, Files.readAllBytes(kept(".1")));
    }

    @Test
    void aFileThatCannotBeCopiedIsNotSavedOver() throws IOException {
        byte[] newer = writeVersion(StructureRegister.VERSION + 1);
        Files.createDirectory(kept(""));
        restart();
        recordOne();
        world.restart();
        assertArrayEquals(newer, Files.readAllBytes(directory.resolve("gregtech.structures.dat")));
    }

    @ParameterizedTest
    @CsvSource({
        "3, 3, 3, 15, 64, 0", "3, 3, 3, 0, 79, 15",
        "10, 10, 5, 15, 64, 0", "10, 10, 5, 4, 76, 14",
        "20, 10, 10, 31, 64, 0", "20, 10, 10, 8, 76, 12"
    })
    void savedSize(int width, int height, int depth, int x0, int y0, int z0) throws IOException {
        String[][] aisles = new String[depth][height];
        for (String[] aisle : aisles) Arrays.fill(aisle, "X".repeat(width));
        aisles[depth - 1][0] = "S" + "X".repeat(width - 1);
        BlockPos pos = new BlockPos(x0, y0, z0);
        TestMultiblock machine = TestMultiblock.place(world, pos, EnumFacing.NORTH, 1, aisles);
        machine.modelled = true;
        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) {
                for (int z = 0; z < depth; z++) {
                    if (x + y + z == 0) continue;
                    world.put(pos.add(-x, y, z), Blocks.IRON_BLOCK.getDefaultState());
                }
            }
        }
        machine.checkStructurePattern();
        assertTrue(machine.isStructureFormed());
        StructureRecord record = register().get(pos);
        assertEquals(width * height * depth, owned(record).size());

        NBTTagCompound tag = StructureRegister.writeRecord(record);
        ByteArrayOutputStream plain = new ByteArrayOutputStream();
        CompressedStreamTools.write(tag, new DataOutputStream(plain));
        ByteArrayOutputStream packed = new ByteArrayOutputStream();
        CompressedStreamTools.writeCompressed(tag, packed);
        System.out.printf(
                "structure record: %d cells in %d cubes, %d bytes, %d compressed%n",
                width * height * depth, record.cells().size(), plain.size(), packed.size());

        world.restart();
        try (var in =
                new FileInputStream(directory.resolve("gregtech.structures.dat").toFile())) {
            NBTTagCompound data = CompressedStreamTools.readCompressed(in).getCompoundTag("data");
            assertEquals(1, data.getInteger("version"));
        }
    }

    private Path kept(String number) {
        return directory.resolve("gregtech.structures.dat.kept" + number);
    }

    private byte[] writeVersion(int version) throws IOException {
        NBTTagCompound data = new NBTTagCompound();
        data.setInteger("version", version);
        return write(data);
    }

    private byte[] write(NBTTagCompound data) throws IOException {
        NBTTagCompound root = new NBTTagCompound();
        root.setTag("data", data);
        Path file = directory.resolve("gregtech.structures.dat");
        try (var out = Files.newOutputStream(file)) {
            CompressedStreamTools.writeCompressed(root, out);
        }
        return Files.readAllBytes(file);
    }

    private void recordOne() {
        TestMultiblock machine = line(AT, 1);
        build(AT, EnumFacing.NORTH, 1);
        machine.checkStructurePattern();
        assertNotNull(register().get(AT));
    }

    private StructureRegister register() {
        return StructureRegister.get(world);
    }

    private void restart() {
        world.restart();
        listen();
    }

    private void listen() {
        register().addListener(new StructureRegister.Listener() {

            @Override
            public void added(StructureRecord record) {
                heard.add("added " + record.id());
            }

            @Override
            public void replaced(StructureRecord old, StructureRecord record) {
                heard.add("replaced " + record.id());
            }

            @Override
            public void removed(StructureRecord record) {
                heard.add("removed " + record.id());
            }
        });
    }

    private TestMultiblock line(BlockPos pos, int longest) {
        return TestMultiblock.place(world, pos, EnumFacing.NORTH, longest, LINE);
    }

    /** Puts iron in the blocks behind a controller. */
    private void build(BlockPos controller, EnumFacing front, int length) {
        for (int i = 1; i <= length; i++) {
            world.put(controller.offset(front.getOpposite(), i), Blocks.IRON_BLOCK.getDefaultState());
        }
    }

    /** @return the block so far behind a controller that faces north */
    private static BlockPos behind(BlockPos controller, int distance) {
        return controller.south(distance);
    }

    private static Set<BlockPos> owned(StructureRecord record) {
        Set<BlockPos> owned = new TreeSet<>();
        record.cells().forEach((cube, indices) -> {
            for (short index : indices) owned.add(StructureRecord.cellPos(cube, index));
        });
        return owned;
    }

    private static void assertOwns(StructureRecord record, BlockPos... positions) {
        assertEquals(new TreeSet<>(Arrays.asList(positions)), owned(record));
    }
}
