package gregtech.api.metatileentity.multiblock;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.GameStateExtension;
import io.netty.buffer.Unpooled;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.init.Blocks;
import net.minecraft.network.PacketBuffer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

/** What a server tells of a machine's state and values, and what a client makes of it. */
@ExtendWith(GameStateExtension.class)
class MultimeshStateTest {

    /** A server's machine with a recipe logic, and a client that watches it. */
    private static final class Line {

        final MultimeshObserver observer = new MultimeshObserver();
        final MultimeshSender sender = new MultimeshSender(TestMultiblock.class);
        final MultimeshShown client = new MultimeshShown();
        /** Players who have come to watch since. */
        final List<MultimeshShown> later = new ArrayList<>();

        final List<MultimeshStatus> sent = new ArrayList<>();
        long tick;

        int progress, duration, recipes;
        boolean suspended, held;

        MultimeshStatus run() {
            tick++;
            client.tick(tick);
            later.forEach(other -> other.tick(tick));
            MultimeshStatus now = observer.recipe(tick, progress, duration, recipes, suspended, held);
            MultimeshStatus told = sender.status(now, recipes, tick);
            if (told != null) {
                sent.add(told);
                receive(client, told);
                later.forEach(other -> receive(other, told));
            }
            return told;
        }

        private void receive(MultimeshShown viewer, MultimeshStatus told) {
            PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
            MultimeshShown.writeStatus(buf, told, sender.ofAnotherRecipe(), tick);
            viewer.receive(buf, tick);
            assertEquals(0, buf.readableBytes());
        }

        /** A player comes to watch, and is told the state as it is. */
        MultimeshShown join() {
            MultimeshShown viewer = new MultimeshShown();
            viewer.receive(roundTrip(observer.last()), tick, tick);
            sender.joined(observer.last());
            later.add(viewer);
            return viewer;
        }

        /** The machine runs back, as one without energy does. */
        void drain(int ticks) {
            for (int i = 0; i < ticks; i++) {
                progress = Math.max(1, progress - 2);
                run();
            }
        }

        void drainUntilTold() {
            int sends = sent.size();
            for (int i = 0; sent.size() == sends && i <= MultimeshSender.DRIFT_APART; i++) drain(1);
            assertEquals(sends + 1, sent.size(), "a drain is told");
        }

        /** Work of 1000 ticks, 600 of them done, and then paused. */
        static Line paused() {
            Line line = new Line();
            line.begin(1000);
            line.run();
            line.advance(599);
            line.hold(MultimeshSender.APART);
            assertEquals(MultimeshState.PAUSED, line.client.state());
            return line;
        }

        void begin(int length) {
            recipes++;
            progress = 1;
            duration = length;
        }

        void advance(int ticks) {
            for (int i = 0; i < ticks; i++) {
                progress++;
                run();
            }
        }

        void hold(int ticks) {
            for (int i = 0; i < ticks; i++) run();
        }

        void end() {
            progress = 0;
            duration = 0;
            run();
        }

        void countsAsTheServer(int within) {
            assertEquals(progress / (double) duration, client.progress(1), within / (double) duration + 1e-9);
        }
    }

    private static MultimeshStatus roundTrip(MultimeshStatus status) {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        status.write(buf, false);
        MultimeshStatus read = MultimeshStatus.read(buf);
        assertEquals(0, buf.readableBytes());
        return read;
    }

    @Test
    void aRecipeFromStartToEndIsToldTwice() {
        Line line = new Line();
        line.hold(20);
        line.begin(200);
        line.run();
        for (int i = 0; i < 199; i++) {
            line.advance(1);
            line.countsAsTheServer(0);
        }
        line.end();

        assertEquals(3, line.sent.size(), "the first sight, the start and the end");
        assertEquals(MultimeshState.ACTIVE, line.sent.get(1).state());
        assertEquals(200, line.sent.get(1).duration());
        assertEquals(MultimeshStatus.IDLE, line.sent.get(2));
    }

    @Test
    void theClientNeverCountsPastTheEnd() {
        MultimeshShown client = new MultimeshShown();
        client.receive(new MultimeshStatus(MultimeshState.ACTIVE, false, 8, 10), 100, 100);
        for (long now = 101; now < 110; now++) client.tick(now);
        assertEquals(1, client.progress(1));
        assertEquals(1, client.progress(0.5F));
    }

    @Test
    void workThatIsHeldUpIsPausedUntilItHasRunAWhile() {
        Line line = new Line();
        line.begin(200);
        line.run();
        line.advance(20);
        int sends = line.sent.size();
        line.hold(30);
        assertEquals(sends + 1, line.sent.size());
        assertEquals(MultimeshState.PAUSED, line.client.state());
        double held = line.client.progress(1);
        line.hold(30);
        assertEquals(held, line.client.progress(1), "a paused client holds what stands");
        line.countsAsTheServer(MultimeshSender.APART);

        // short of energy: it runs backwards, and advances now and then
        for (int i = 0; i < 40; i++) {
            line.progress += i % 2 == 0 ? 1 : -2;
            line.run();
            assertEquals(MultimeshState.PAUSED, line.client.state(), "it stays paused");
        }

        line.advance(MultimeshObserver.RESUMED);
        assertEquals(MultimeshState.ACTIVE, line.client.state());
        line.countsAsTheServer(0);
    }

    @Test
    void aPausedMachineThatRunsBackIsFollowedEvenly() {
        Line line = Line.paused();
        int sends = line.sent.size();
        line.drainUntilTold();
        double told = line.sent.get(sends).progress() / 1000.0;

        double before = line.client.progress(1);
        for (int i = 0; i < MultimeshShown.SLIDE; i++) {
            line.drain(1);
            double shown = line.client.progress(1);
            // two ticks of work a tick run back, so the client steps by as much or less
            assertTrue(shown < before && before - shown <= 0.002 + 1e-9, "step of " + (before - shown));
            before = shown;
        }
        assertEquals(told, line.client.progress(1), 1e-9);
        assertTrue(line.sent.size() <= sends + 3, "not each tick");

        // to the bottom, where it stands
        line.drain(400);
        line.hold(MultimeshSender.DRIFT_APART + MultimeshShown.SLIDE);
        assertEquals(1, line.progress);
        line.countsAsTheServer(MultimeshSender.DRIFT);
    }

    @Test
    void nothingIsSentWhileAPausedProgressStands() {
        Line line = Line.paused();
        int sends = line.sent.size();
        line.hold(200);
        assertEquals(sends, line.sent.size(), "outputs that wait");

        line.drain(400);
        line.hold(MultimeshSender.DRIFT_APART);
        sends = line.sent.size();
        line.hold(200);
        assertEquals(sends, line.sent.size(), "run back to the bottom");

        line = Line.paused();
        line.suspended = true;
        line.hold(MultimeshSender.APART);
        sends = line.sent.size();
        line.drain(200);
        assertEquals(sends, line.sent.size(), "suspended");
    }

    @Test
    void aPausedProgressSlidesToWhereItIsToldToBe() {
        MultimeshShown client = new MultimeshShown();
        client.receive(new MultimeshStatus(MultimeshState.PAUSED, false, 100, 200), 1, 1);
        assertEquals(0.5, client.progress(1), "the first sight at once");
        client.receive(new MultimeshStatus(MultimeshState.PAUSED, false, 70, 200), 2, 2);
        assertEquals(0.5, client.progress(1));
        for (long now = 3; now < 3 + MultimeshShown.SLIDE / 2; now++) client.tick(now);
        assertEquals(85 / 200.0, client.progress(1), 1e-9);
        for (long now = 13; now < 13 + MultimeshShown.SLIDE; now++) client.tick(now);
        assertEquals(70 / 200.0, client.progress(1), 1e-9);
        assertEquals(70 / 200.0, client.progress(0), 1e-9);
    }

    @Test
    void anythingButACorrectionIsTakenAtOnceThoughAProgressSlides() {
        for (MultimeshStatus told : List.of(
                new MultimeshStatus(MultimeshState.ACTIVE, false, 80, 200),
                new MultimeshStatus(MultimeshState.PAUSED, true, 80, 200),
                new MultimeshStatus(MultimeshState.PAUSED, false, 80, 300),
                MultimeshStatus.IDLE)) {
            MultimeshShown client = new MultimeshShown();
            client.receive(new MultimeshStatus(MultimeshState.PAUSED, false, 100, 200), 1, 1);
            client.receive(new MultimeshStatus(MultimeshState.PAUSED, false, 60, 200), 2, 2);
            client.tick(3);
            client.receive(told, 3, 3);
            double expected = told.duration() == 0 ? 0 : told.progress() / (double) told.duration();
            assertEquals(expected, client.progress(0), 1e-9, told.toString());
            assertEquals(expected, client.progress(1), 1e-9, told.toString());

            // and no slide goes on: running work counts, and anything else holds
            client.tick(4);
            if (told.state() == MultimeshState.ACTIVE) expected += 1.0 / told.duration();
            assertEquals(expected, client.progress(1), 1e-9, told.toString());
        }
    }

    @Test
    void workThatRunsOnAfterADrainIsShownAsTheServerHasIt() {
        Line line = Line.paused();
        line.drain(MultimeshSender.DRIFT_APART + MultimeshShown.SLIDE / 2);
        line.advance(MultimeshObserver.RESUMED + MultimeshSender.APART);
        assertEquals(MultimeshState.ACTIVE, line.client.state());
        line.countsAsTheServer(MultimeshSender.APART);
        line.advance(MultimeshShown.SLIDE);
        line.countsAsTheServer(MultimeshSender.APART);
    }

    @Test
    void anotherRecipeThatIsPausedTooIsShownAtOnce() {
        Line line = Line.paused();
        int sends = line.sent.size();
        // done and begun again, of the same length, before it was taken as running
        line.begin(1000);
        line.hold(MultimeshSender.APART);
        assertEquals(sends + 1, line.sent.size());
        assertEquals(MultimeshState.PAUSED, line.client.state());
        line.countsAsTheServer(0);
    }

    @Test
    void aViewerWhoComesDuringADrainAgreesAfterTheNextCorrection() {
        Line line = Line.paused();
        line.drain(MultimeshSender.DRIFT_APART + 7);
        MultimeshShown viewer = line.join();
        assertEquals(line.progress / 1000.0, viewer.progress(1), 1e-9, "told as it is");
        assertNotEquals(line.client.progress(1), viewer.progress(1));
        int sends = line.sent.size();
        line.drainUntilTold();
        line.drain(MultimeshShown.SLIDE);
        assertEquals(line.client.progress(1), viewer.progress(1), 1e-9);
    }

    @Test
    void aMachineItsOwnerSuspendsKeepsTheStateForWhoeverSeesIt() {
        Line line = new Line();
        line.begin(200);
        line.run();
        line.advance(20);
        line.suspended = true;
        line.hold(10);
        assertEquals(MultimeshState.ACTIVE, line.client.state());
        assertTrue(line.client.suspended());
        double held = line.client.progress(1);
        line.hold(40);
        assertEquals(held, line.client.progress(1));

        MultimeshShown later = new MultimeshShown();
        later.receive(roundTrip(line.observer.last()), line.tick, line.tick);
        assertEquals(MultimeshState.ACTIVE, later.state());
        assertTrue(later.suspended());
        assertEquals(held, later.progress(1), 0.05);

        line.suspended = false;
        line.advance(1);
        line.advance(MultimeshSender.APART);
        assertFalse(line.client.suspended());
        line.countsAsTheServer(0);
    }

    @Test
    void aReloadKnowsTheStateFromTheSavedWork() {
        assertEquals(
                MultimeshState.ACTIVE,
                new MultimeshObserver().recipe(1, 5, 20, 0, true, false).state());
        assertEquals(
                MultimeshState.PAUSED,
                new MultimeshObserver().recipe(1, 5, 20, 0, true, true).state());
        assertEquals(
                MultimeshState.IDLE,
                new MultimeshObserver().recipe(1, 0, 0, 0, true, false).state());
    }

    @Test
    void recipesBackToBackAreEachTold() {
        Line line = new Line();
        line.begin(50);
        line.run();
        line.advance(49);
        int sends = line.sent.size();
        line.begin(50);
        line.run();
        assertEquals(sends + 1, line.sent.size(), "the next recipe, as long as the last");
        assertEquals(MultimeshState.ACTIVE, line.client.state());
        line.countsAsTheServer(0);
    }

    @Test
    void workThatRunsAheadOfTheCountIsToldNowAndThen() {
        Line line = new Line();
        line.begin(10000);
        line.run();
        for (int i = 0; i < 100; i++) {
            line.progress += 3;
            line.run();
        }
        assertTrue(line.sent.size() > 1);
        assertTrue(line.sent.size() <= 2 + 100 / MultimeshSender.DRIFT_APART, "not each tick");
    }

    @Test
    void aMachineThatOnlyRunsOrDoesNot() {
        MultimeshObserver observer = new MultimeshObserver();
        assertEquals(MultimeshState.IDLE, observer.running(false, false).state());
        assertEquals(MultimeshState.ACTIVE, observer.running(true, false).state());
        assertEquals(new MultimeshStatus(MultimeshState.ACTIVE, true, 0, 0), observer.running(false, true));
    }

    @Test
    void valuesAreClampedRoundedAndLookedAtNowAndThen() {
        assertEquals(0, MultimeshSender.toByte(Float.NaN));
        assertEquals(0, MultimeshSender.toByte(null));
        assertEquals(0, MultimeshSender.toByte(-3F));
        assertEquals(255, MultimeshSender.toByte(7F));
        assertEquals(128, MultimeshSender.toByte(0.5F));
        assertEquals(1, MultimeshSender.toByte(1 / 255F));

        MultimeshSender sender = new MultimeshSender(TestMultiblock.class);
        int looks = 0;
        for (long tick = 1; tick <= 100; tick++) {
            if (sender.looksAtValues(tick)) looks++;
        }
        assertEquals(10, looks);
    }

    @Test
    void onlyAValueWhoseByteChangedIsSent() {
        MultimeshSender sender = new MultimeshSender(TestMultiblock.class);
        Map<String, Float> values = new LinkedHashMap<>();
        values.put("fill", 0F);
        values.put("heat", 0.5F);
        assertEquals(Map.of("fill", 0, "heat", 128), sender.changed(values), "the first time, to name them");
        assertEquals(Map.of(), sender.changed(values));
        values.put("heat", 0.5001F);
        assertEquals(Map.of(), sender.changed(values));
        values.put("heat", 1F);
        assertEquals(Map.of("heat", 255), sender.changed(values));
        values.remove("heat");
        assertEquals(Map.of("heat", 0), sender.changed(values));

        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        MultimeshShown.writeValues(buf, new HashMap<>(Map.of("fill", 255)));
        MultimeshShown client = new MultimeshShown();
        assertFalse(client.knows("fill"));
        client.receiveValues(buf);
        assertEquals(1, client.value("fill"));
        assertEquals(0, client.value("heat"));
        assertTrue(client.knows("fill"));
    }

    @Test
    void anOldStatusThatWaitedForAWatcherDoesNotTakeAClientBack() {
        MultimeshShown client = new MultimeshShown();
        // the whole state, sent to a player who has just come to watch
        client.receive(new MultimeshStatus(MultimeshState.ACTIVE, false, 3000, 6000), 3000, 3000);
        // then what was queued while nobody watched
        client.receive(MultimeshStatus.IDLE, 0, 3000);
        client.receive(new MultimeshStatus(MultimeshState.ACTIVE, false, 1, 6000), 1, 3000);
        client.tick(3001);
        assertEquals(MultimeshState.ACTIVE, client.state());
        assertEquals(3001 / 6000.0, client.progress(1), 1e-9);

        // the whole state may hold what the others have not been sent yet
        client.receive(new MultimeshStatus(MultimeshState.PAUSED, false, 3002, 6000), 3002, 3002);
        client.receive(new MultimeshStatus(MultimeshState.ACTIVE, false, 1, 6000), 1, 3002);
        assertEquals(MultimeshState.PAUSED, client.state(), "what was seen before is left out");

        // a client that has been told that the structure broke takes what comes after
        client.reset();
        client.receive(new MultimeshStatus(MultimeshState.ACTIVE, false, 1, 6000), 1, 3001);
        assertEquals(3001 / 6000.0, client.progress(1), 1e-9, "counted on from when it was seen");
    }

    @Test
    void aClientOfASlowServerDoesNotRunAhead() {
        MultimeshShown client = new MultimeshShown();
        client.receive(new MultimeshStatus(MultimeshState.ACTIVE, false, 0, 2000), 0, 0);
        long time = 0;
        double before = 0;
        // ten server ticks a second against twenty of the client, whose time the server sets right every 20 ticks
        for (int tick = 1; tick <= 2000; tick++) {
            client.tick(++time);
            if (tick % 2 == 0 && tick / 2 % 20 == 0) time = tick / 2;
            double shown = client.progress(1);
            assertTrue(shown >= before, "never backwards");
            assertTrue(shown * 2000 <= tick / 2 + 20, "at most the time between two corrections ahead");
            before = shown;
        }
        assertEquals(0.5, before, 0.011);
    }

    @Test
    void aViewerWhoJoinsWhileAChangeIsHeldBackIsSetRight() {
        MultimeshSender sender = new MultimeshSender(TestMultiblock.class);
        MultimeshStatus active = new MultimeshStatus(MultimeshState.ACTIVE, false, 1, 200);
        assertNotNull(sender.status(MultimeshStatus.IDLE, 0, 1));
        assertNull(sender.status(active, 0, 2), "held back");
        sender.joined(active);
        assertNull(sender.status(MultimeshStatus.IDLE, 0, 3));
        assertEquals(MultimeshStatus.IDLE, sender.status(MultimeshStatus.IDLE, 0, 1 + MultimeshSender.APART));
        assertNull(sender.status(MultimeshStatus.IDLE, 0, 100), "once");

        sender.joined(MultimeshStatus.IDLE);
        assertNull(sender.status(MultimeshStatus.IDLE, 0, 200), "a viewer told what all know changes nothing");
    }

    @Test
    void workThatIsGoneIsIdleThoughTheMachineIsSuspended() {
        Line line = new Line();
        line.begin(200);
        line.run();
        line.advance(20);
        line.suspended = true;
        line.hold(10);
        // broken and formed again: the recipe is dropped
        line.progress = 0;
        line.duration = 0;
        line.hold(10);
        assertEquals(MultimeshState.IDLE, line.client.state());
        assertTrue(line.client.suspended());
    }

    @Test
    void aMachineFormedAnewForgetsWhatItShowed(@TempDir Path directory) {
        StructureTestWorld world = new StructureTestWorld(directory);
        BlockPos at = new BlockPos(5, 64, 5);
        TestMultiblock machine =
                TestMultiblock.place(world, at, EnumFacing.NORTH, 1, new String[] {"X"}, new String[] {"S"});
        world.put(at.south(), Blocks.IRON_BLOCK.getDefaultState());
        machine.modelled = true;
        machine.checkStructurePattern();

        machine.running = true;
        machine.sendMultimesh();
        machine.suspended = true;
        machine.sendMultimesh();
        assertEquals(MultimeshState.ACTIVE, machine.getMultimeshStatus().state(), "kept while suspended");

        machine.invalidateStructure();
        machine.structurePattern.clearCache();
        machine.checkStructurePattern();
        assertTrue(machine.isStructureFormed());
        machine.sendMultimesh();
        assertEquals(MultimeshState.IDLE, machine.getMultimeshStatus().state());
    }

    @Test
    void aMachineThatDoesNotGrowIsOfSizeOne(@TempDir Path directory) {
        StructureTestWorld world = new StructureTestWorld(directory);
        BlockPos at = new BlockPos(5, 64, 5);
        TestMultiblock fixed =
                TestMultiblock.place(world, at, EnumFacing.NORTH, 1, new String[] {"X"}, new String[] {"S"});
        world.put(at.south(), Blocks.IRON_BLOCK.getDefaultState());
        fixed.checkStructurePattern();
        assertEquals(1, fixed.getMultimeshCount());
    }

    @Test
    void aValueNameTooLongToReadIsNotSent() {
        MultimeshSender sender = new MultimeshSender(TestMultiblock.class);
        String longest = "a".repeat(MultimeshShown.NAME);
        Map<String, Integer> changed = sender.changed(Map.of(longest, 1F, longest + "a", 1F));
        assertEquals(Map.of(longest, 255), changed);
        assertEquals(Map.of(longest, 255), sender.values());
    }

    @Test
    void aMachineWithoutAModelSendsNothingMore(@TempDir Path directory) {
        StructureTestWorld world = new StructureTestWorld(directory);
        BlockPos at = new BlockPos(5, 64, 5);
        TestMultiblock machine =
                TestMultiblock.place(world, at, EnumFacing.NORTH, 1, new String[] {"X"}, new String[] {"S"});
        world.put(at.south(), Blocks.IRON_BLOCK.getDefaultState());
        machine.checkStructurePattern();
        assertTrue(machine.isStructureFormed());

        int plain = initial(machine);
        machine.modelled = true;
        assertEquals(
                plain + 5,
                initial(machine),
                "a state, progress and duration of nothing, the time they were seen at, and no values told yet");
        try {
            MultimeshUse.setOnServer(false);
            assertEquals(plain, initial(machine), "models are off on this server");
        } finally {
            MultimeshUse.setOnServer(true);
        }
    }

    @Test
    void aClientWhoJoinsKnowsWhetherTheValuesHaveBeenTold(@TempDir Path directory) {
        StructureTestWorld world = new StructureTestWorld(directory);
        BlockPos at = new BlockPos(5, 64, 5);
        TestMultiblock machine =
                TestMultiblock.place(world, at, EnumFacing.NORTH, 1, new String[] {"X"}, new String[] {"S"});
        world.put(at.south(), Blocks.IRON_BLOCK.getDefaultState());
        machine.modelled = true;
        machine.checkStructurePattern();

        assertFalse(joined(machine, directory).toldValues(), "before the server has looked");
        machine.sendMultimesh();
        assertTrue(joined(machine, directory).toldValues(), "told, though this machine gives none");
    }

    /** @return what a client has that is sent the whole of a machine */
    private static MultimeshShown joined(TestMultiblock machine, Path directory) {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        machine.writeInitialSyncData(buf);
        StructureTestWorld world = new StructureTestWorld(directory);
        TestMultiblock copy = TestMultiblock.place(
                world, machine.getPos(), EnumFacing.NORTH, 1, new String[] {"X"}, new String[] {"S"});
        copy.receiveInitialSyncData(buf);
        assertEquals(0, buf.readableBytes());
        return copy.getMultimeshShown();
    }

    private static int initial(TestMultiblock machine) {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        machine.writeInitialSyncData(buf);
        return buf.readableBytes();
    }
}
