package gregtech.api.metatileentity.multiblock;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.GameStateExtension;
import gregtech.api.metatileentity.MetaTileEntityHolder;
import gregtech.common.multimesh.MultimeshFeed;
import gregtech.common.multimesh.MultimeshRecord;
import gregtech.core.network.packets.PacketMultimeshes.Change;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.init.Blocks;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

/** What each player is told as machines form, change and go, and as players come to watch them. */
@ExtendWith(GameStateExtension.class)
class MultimeshFeedTest {

    private static final BlockPos AT = new BlockPos(5, 64, 5);
    private static final String[][] LINE = {{"X"}, {"S"}};

    @TempDir
    Path directory;

    private StructureTestWorld world;
    private MultimeshFeed<String> feed;
    /** The cubes each player watches. */
    private final Map<String, Set<BlockPos>> watching = new LinkedHashMap<>();
    /** How often the feed has asked who watches. */
    private int asked;

    @BeforeEach
    void open() {
        world = new StructureTestWorld(directory);
        watching.put("near", new HashSet<>(Set.of(cube(AT))));
        watching.put("far", new HashSet<>(Set.of(new BlockPos(40, 4, 40))));
        listen();
    }

    @Test
    void aMachineThatFormsIsSentToWhoWatchesIt() {
        TestMultiblock machine = modelled(AT, 4);
        build(AT, 2);
        machine.fitted.put("left", "coil");
        machine.checkStructurePattern();

        Map<String, List<Change>> sent = tick();
        assertEquals(Set.of("near"), sent.keySet());
        Change change = only(sent.get("near"));
        assertEquals(1, change.id());
        assertEquals(
                new MultimeshRecord(
                        AT,
                        EnumFacing.NORTH,
                        EnumFacing.NORTH,
                        false,
                        2,
                        "gregtech:multimesh/test",
                        Map.of("left", "coil"),
                        Set.of(cube(AT))),
                change.record());

        machine.checkStructurePattern();
        assertEquals(Map.of(), tick(), "a check that finds nothing new sends nothing");
    }

    @Test
    void whatIsHeardInATickIsSentAsTheNextOneEnds() {
        TestMultiblock machine = modelled(AT, 1);
        build(AT, 1);
        machine.checkStructurePattern();

        // the tick the machine formed in ends: its blocks have not been sent yet
        assertEquals(Map.of(), end());
        feed.startTick();
        assertEquals(Set.of("near"), end().keySet());
        assertEquals(Map.of(), end());
    }

    @Test
    void aNewCountOrComponentIsSent() {
        TestMultiblock machine = modelled(AT, 4);
        build(AT, 2);
        machine.checkStructurePattern();
        tick();

        build(AT, 3);
        machine.structurePattern.clearCache();
        machine.checkStructurePattern();
        assertEquals(3, only(tick().get("near")).record().count());

        machine.fitted.put("left", "coil");
        machine.checkStructurePattern();
        Change change = only(tick().get("near"));
        assertEquals(1, change.id());
        assertEquals(Map.of("left", "coil"), change.record().fitted());
    }

    @Test
    void aFlipIsSent() {
        TestMultiblock machine =
                TestMultiblock.place(world, AT, EnumFacing.NORTH, 1, new String[] {"X "}, new String[] {"SY"});
        machine.modelled = true;
        machine.flips = true;
        build(AT, 1);
        world.put(AT.west(), Blocks.GOLD_BLOCK.getDefaultState());
        machine.checkStructurePattern();
        assertFalse(only(tick().get("near")).record().mirrored());

        world.put(AT.west(), Blocks.AIR.getDefaultState());
        world.put(AT.east(), Blocks.GOLD_BLOCK.getDefaultState());
        machine.checkStructurePattern();
        assertTrue(only(tick().get("near")).record().mirrored());
    }

    @Test
    void aFailedCheckAndARemovedControllerAreSent() {
        TestMultiblock machine = modelled(AT, 1);
        build(AT, 1);
        machine.checkStructurePattern();
        tick();

        world.put(AT.south(), Blocks.AIR.getDefaultState());
        machine.checkStructurePattern();
        assertEquals(List.of(new Change(1, null)), tick().get("near"));

        build(AT, 1);
        machine.structurePattern.clearCache();
        machine.checkStructurePattern();
        tick();
        machine.onRemoval();
        assertEquals(List.of(new Change(2, null)), tick().get("near"));
    }

    @Test
    void anUnloadSendsNothing() {
        BlockPos pos = new BlockPos(5, 64, 14);
        TestMultiblock machine = TestMultiblock.place(
                world, pos, EnumFacing.NORTH, 1, new String[] {"X"}, new String[] {"X"}, new String[] {"S"});
        machine.modelled = true;
        build(pos, 2);
        watching.get("near").add(cube(pos));
        machine.checkStructurePattern();
        assertEquals(
                Set.of(cube(pos), cube(pos.south(2))),
                only(tick().get("near")).record().cubes());

        world.unloaded.add(cube(pos.south(2)));
        machine.checkStructurePattern();
        machine.onUnload();
        assertEquals(Map.of(), tick());
    }

    @Test
    void aPlayerWhoComesToWatchIsSentEveryRecordOfTheCube() {
        TestMultiblock machine = modelled(AT, 1);
        build(AT, 1);
        machine.checkStructurePattern();
        BlockPos beside = AT.east(3);
        TestMultiblock other = modelled(beside, 1);
        build(beside, 1);
        other.checkStructurePattern();
        tick();

        feed.watched("late", register().inCube(cube(AT)));
        Map<String, List<Change>> sent = tick();
        assertEquals(Set.of("late"), sent.keySet());
        assertEquals(
                List.of(1L, 2L),
                sent.get("late").stream().map(Change::id).sorted().toList());
    }

    @Test
    void afterARestartTheReadRecordIsSentAndAControllerThatConfirmsItSendsNothing() {
        TestMultiblock machine = modelled(AT, 4);
        build(AT, 2);
        machine.checkStructurePattern();
        restart();

        feed.watched("near", register().inCube(cube(AT)));
        assertEquals(2, only(tick().get("near")).record().count());

        TestMultiblock loaded = modelled(AT, 4);
        loaded.checkStructurePattern();
        assertTrue(loaded.isStructureFormed());
        assertEquals(Map.of(), tick());
    }

    @Test
    void aControllerThatFindsSomethingElseSendsIt() {
        TestMultiblock machine = modelled(AT, 4);
        build(AT, 2);
        machine.checkStructurePattern();
        restart();
        build(AT, 3);

        modelled(AT, 4).checkStructurePattern();
        Change change = only(tick().get("near"));
        assertEquals(1, change.id());
        assertEquals(3, change.record().count());
    }

    @Test
    void aCubeThatLoadsWithoutTheControllerSendsTheRemoval() {
        TestMultiblock machine = modelled(AT, 1);
        build(AT, 1);
        machine.checkStructurePattern();
        tick();

        register().cubeLoaded(0, 4, 0, pos -> new MetaTileEntityHolder());
        assertEquals(List.of(new Change(1, null)), tick().get("near"));
    }

    @Test
    void aBlockBrokenWhileTheControllerIsNotLoadedSendsNothing() {
        TestMultiblock machine = modelled(AT, 1);
        build(AT, 1);
        machine.checkStructurePattern();
        restart();

        world.put(AT.south(), Blocks.AIR.getDefaultState());
        assertEquals(Map.of(), tick());
        feed.watched("near", register().inCube(cube(AT)));
        assertNotNull(only(tick().get("near")).record(), "the record stands until the controller looks");
    }

    @Test
    void theSecondOfTwoSharingMachinesIsSentOnceTheFirstIsGone() {
        TestMultiblock first = modelled(AT, 1);
        TestMultiblock second = TestMultiblock.place(world, AT.south(2), EnumFacing.SOUTH, 1, LINE);
        second.modelled = true;
        build(AT, 1);
        first.checkStructurePattern();
        second.checkStructurePattern();
        assertEquals(1, only(tick().get("near")).id());

        first.onRemoval();
        assertEquals(List.of(new Change(1, null)), tick().get("near"));
        second.checkStructurePattern();
        Change change = only(tick().get("near"));
        assertEquals(2, change.id());
        assertEquals(AT.south(2), change.record().controller());
    }

    @Test
    void aTickSendsOneListWithTheLastStateOfEachMachine() {
        TestMultiblock machine = modelled(AT, 1);
        build(AT, 1);
        machine.checkStructurePattern();
        BlockPos beside = AT.east(3);
        TestMultiblock other = modelled(beside, 1);
        build(beside, 1);
        other.checkStructurePattern();
        // the first goes again before anything was sent, and is heard of last
        machine.onRemoval();

        Map<String, List<Change>> sent = tick();
        assertEquals(Set.of("near"), sent.keySet());
        assertEquals(List.of(2L, 1L), sent.get("near").stream().map(Change::id).toList());
        assertNull(sent.get("near").get(1).record());
    }

    @Test
    void aMachineWithoutAModelSendsNothingAndNobodyIsLookedFor() {
        TestMultiblock machine = line(AT, 4);
        build(AT, 2);
        machine.checkStructurePattern();
        feed.watched("late", register().inCube(cube(AT)));
        build(AT, 3);
        machine.structurePattern.clearCache();
        machine.checkStructurePattern();
        machine.onRemoval();

        assertEquals(Map.of(), tick());
        assertEquals(0, asked);
    }

    @Test
    void aMachineThatGainsAModelIsSentAndOneThatLosesItIsSentAsGone() {
        TestMultiblock machine = line(AT, 1);
        build(AT, 1);
        machine.checkStructurePattern();
        assertEquals(Map.of(), tick());

        machine.modelled = true;
        machine.checkStructurePattern();
        assertNotNull(only(tick().get("near")).record());

        machine.modelled = false;
        machine.checkStructurePattern();
        assertEquals(List.of(new Change(1, null)), tick().get("near"));
    }

    @Test
    void aRefusedMachineWhoseRecordIsKeptIsDroppedAndToldOfAgainOnceItForms() {
        BlockPos pos = new BlockPos(5, 64, 14);
        TestMultiblock machine = TestMultiblock.place(
                world, pos, EnumFacing.NORTH, 1, new String[] {"X"}, new String[] {"X"}, new String[] {"S"});
        machine.modelled = true;
        build(pos, 2);
        machine.checkStructurePattern();
        assertNotNull(only(tick().get("near")).record());

        world.unloaded.add(cube(pos.south(2)));
        machine.refused = true;
        machine.checkStructurePattern();
        assertFalse(machine.isStructureFormed());
        assertNotNull(register().get(pos));
        assertEquals(Map.of("near", List.of(new Change(1, null))), tick());
        machine.checkStructurePattern();
        assertEquals(Map.of(), tick(), "told once");

        // who comes now hears nothing of it
        watching.put("late", Set.of(cube(pos)));
        feed.watched("late", register().standingInCube(cube(pos)));
        assertEquals(Map.of(), tick());

        world.unloaded.clear();
        machine.refused = false;
        machine.checkStructurePattern();
        assertTrue(machine.isStructureFormed());
        Map<String, List<Change>> sent = tick();
        assertEquals(Set.of("near", "late"), sent.keySet());
        sent.values().forEach(changes -> {
            assertEquals(1, only(changes).id());
            assertNotNull(only(changes).record());
        });
    }

    @Test
    void whoWatchesOnlyACubeTheMachineHasLeftIsToldThatItIsGone() {
        BlockPos pos = new BlockPos(5, 64, 14);
        TestMultiblock machine =
                TestMultiblock.place(world, pos, EnumFacing.NORTH, 2, new String[] {"X"}, new String[] {"S"});
        machine.modelled = true;
        build(pos, 2);
        watching.get("near").add(cube(pos));
        watching.put("behind", Set.of(cube(pos.south(2))));
        machine.checkStructurePattern();
        assertEquals(Set.of("near", "behind"), tick().keySet());

        world.put(pos.south(2), Blocks.AIR.getDefaultState());
        machine.structurePattern.clearCache();
        machine.checkStructurePattern();
        Map<String, List<Change>> sent = tick();
        assertEquals(1, only(sent.get("near")).record().count());
        assertEquals(List.of(new Change(1, null)), sent.get("behind"));
    }

    private static <T> T only(List<T> list) {
        assertNotNull(list);
        assertEquals(1, list.size());
        return list.get(0);
    }

    private static BlockPos cube(BlockPos pos) {
        return StructureRecord.cubeOf(pos);
    }

    private StructureRegister register() {
        return StructureRegister.get(world);
    }

    private void listen() {
        feed = new MultimeshFeed<>(cubes -> {
            asked++;
            return watching.keySet().stream()
                    .filter(player -> !Collections.disjoint(watching.get(player), cubes))
                    .toList();
        });
        register().addListener(feed);
    }

    /** A server that starts again has nothing queued. */
    private void restart() {
        world.restart();
        world.tiles.clear();
        listen();
    }

    /** A whole tick of the world passes. */
    private Map<String, List<Change>> tick() {
        feed.startTick();
        return end();
    }

    private Map<String, List<Change>> end() {
        Map<String, List<Change>> sent = new LinkedHashMap<>();
        feed.endTick((player, changes) -> assertNull(sent.put(player, new ArrayList<>(changes)), "one per tick"));
        return sent;
    }

    private TestMultiblock line(BlockPos pos, int longest) {
        return TestMultiblock.place(world, pos, EnumFacing.NORTH, longest, LINE);
    }

    private TestMultiblock modelled(BlockPos pos, int longest) {
        TestMultiblock machine = line(pos, longest);
        machine.modelled = true;
        return machine;
    }

    private void build(BlockPos controller, int length) {
        for (int i = 1; i <= length; i++) {
            world.put(controller.south(i), Blocks.IRON_BLOCK.getDefaultState());
        }
    }
}
