package gregtech.common.pipelike.expectations;

import static org.junit.jupiter.api.Assertions.assertTrue;

import gregtech.Bootstrap;
import gregtech.api.capability.GregtechCapabilities;
import gregtech.api.capability.IEnergyContainer;
import gregtech.common.pipelike.expectations.PipeProbes.EnergyLoad;
import gregtech.common.pipelike.expectations.PipeProbes.FluidFeed;
import gregtech.common.pipelike.expectations.PipeProbes.FluidTap;
import gregtech.common.pipelike.expectations.PipeProbes.ItemBin;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.ref.Reference;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.LongSupplier;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.items.CapabilityItemHandler;
import net.minecraftforge.items.IItemHandler;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * What one connected network costs as it grows, for every bed. Each case builds a single network of a given size and
 * shape with a given number of sources and sinks, checks that it is carrying what it should, and then times its ticks.
 *
 * <p>Runs only with {@code GTCEUR_PIPE_SCALE=1} in the environment; {@code GTCEUR_PIPE_SCALE_SIZES} takes a
 * comma-separated list of network sizes (powers of two), {@code GTCEUR_PIPE_SCALE_ENDS} a list of how many sources and
 * as many sinks to try, {@code GTCEUR_PIPE_SCALE_SHAPES} a list of shapes (trunk, comb, grid),
 * {@code GTCEUR_PIPE_SCALE_AMPERES} how many amperes each energy source offers a tick (a sink takes one), and
 * {@code GTCEUR_PIPE_SCALE_BEDS} a list of words of which a bed's name must contain one. Rows go to
 * {@code build/pipe-scale/scale.tsv} as each case finishes. The test task gives these runs a larger heap, since the largest networks do not fit the usual one.
 *
 * <p>The world here is a map in memory, so a time in a row is the pipes' own work on one thread with a warm cache and
 * no chunks, saving or other mods. Compare rows of one run with each other and across beds; a row says nothing about
 * the server tick a player would see. The counts beside the times (what was delivered, how many tiles the pipes asked
 * the world for) do not depend on the machine.
 */
@EnabledIfEnvironmentVariable(named = "GTCEUR_PIPE_SCALE", matches = "1")
class PipeScaleExperiments {

    private static final BlockPos ORIGIN = new BlockPos(0, 64, 0);
    private static final long VOLTAGE = 32;
    /** Sources, and as many sinks, tried on every energy and item network. */
    private static final int[] ENDS = Arrays.stream(System.getenv()
                    .getOrDefault("GTCEUR_PIPE_SCALE_ENDS", "1,16,64")
                    .split(","))
            .mapToInt(count -> Integer.parseInt(count.trim()))
            .toArray();

    /**
     * Amperes every energy source offers each tick. A sink takes one, so with as many sinks as sources anything over
     * one is a surplus: each source then looks at every machine on the network for room and finds none.
     */
    private static final long OFFERED_AMPERES =
            Long.parseLong(System.getenv().getOrDefault("GTCEUR_PIPE_SCALE_AMPERES", "1"));

    private static final List<String> SHAPES = Arrays.stream(System.getenv()
                    .getOrDefault("GTCEUR_PIPE_SCALE_SHAPES", "trunk,comb,grid")
                    .split(","))
            .map(shape -> shape.trim().toUpperCase(java.util.Locale.ROOT))
            .toList();

    private static final String HEADER = String.join(
            "\t",
            "bed",
            "family",
            "case",
            "shape",
            "pipes",
            "sources",
            "sinks",
            "other_nets",
            "warm_up_ticks",
            "measured",
            "ns_mean",
            "ns_median",
            "ns_p99",
            "ns_max",
            "worst_tick_mod_200",
            "tile_reads_per_tick",
            "offered_per_tick",
            "delivered_per_tick",
            "held_mb",
            "unit",
            "note");

    private static final Path OUT = Path.of("build", "pipe-scale", "scale.tsv");

    /** False during the first pass, which only warms the JIT. */
    private boolean recording;
    /** Heap in use before the case in hand built anything, and what the case held when it reported; -1 until then. */
    private long heapBefore;

    private long heapHeld;

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
    }

    @Test
    void measure() throws IOException {
        int[] sizes = Arrays.stream(System.getenv()
                        .getOrDefault("GTCEUR_PIPE_SCALE_SIZES", "1024,4096,16384")
                        .split(","))
                .mapToInt(size -> Integer.parseInt(size.trim()))
                .toArray();
        Files.createDirectories(OUT.getParent());
        Files.write(OUT, List.of(HEADER));
        String[] wanted =
                System.getenv().getOrDefault("GTCEUR_PIPE_SCALE_BEDS", "").split(",");
        for (PipeBeds.Named bed : PipeBeds.all()) {
            if (Arrays.stream(wanted)
                    .map(String::trim)
                    .noneMatch(word -> bed.name().contains(word))) continue;
            recording = false;
            runAll(bed, new int[] {256});
            recording = true;
            runAll(bed, sizes);
        }
    }

    private void runAll(PipeBeds.Named bed, int[] sizes) {
        for (Shape shape : Shape.values()) {
            if (!SHAPES.contains(shape.name())) continue;
            for (int size : sizes) {
                for (int ends : ENDS) {
                    for (Family family : new Family[] {Family.ENERGY, Family.ITEM}) {
                        guard(
                                bed,
                                family,
                                "carry",
                                shape,
                                size,
                                ends,
                                ends,
                                0,
                                () -> carry(bed, family, shape, size, ends, ends));
                    }
                }
                for (String state : new String[] {"flowing", "stalled", "empty"}) {
                    guard(bed, Family.FLUID, state, shape, size, 0, 0, 0, () -> fluid(bed, shape, size, state));
                }
                for (Family family : Family.values()) {
                    guard(bed, family, "edit", shape, size, 0, 0, 0, () -> edit(bed, family, shape, size, 0));
                    guard(bed, family, "save", shape, size, 0, 0, 0, () -> save(bed, family, shape, size));
                }
            }
        }
        int largest = sizes[sizes.length - 1];
        for (Family family : Family.values()) {
            guard(
                    bed,
                    family,
                    "edit",
                    Shape.TRUNK,
                    largest,
                    0,
                    0,
                    2048,
                    () -> edit(bed, family, Shape.TRUNK, largest, 2048));
        }
    }

    /** Runs one case; a case that overflows the stack or the heap is a result, written as a row, and the rest go on. */
    private void guard(
            PipeBeds.Named bed,
            Family family,
            String scenario,
            Shape shape,
            int size,
            int sources,
            int sinks,
            int otherNets,
            Runnable body) {
        heapBefore = heapInUse();
        heapHeld = -1;
        String failure = null;
        try {
            body.run();
        } catch (StackOverflowError tooDeep) {
            failure = "overflowed the stack: " + deepestPipeFrame(tooDeep);
        } catch (OutOfMemoryError tooBig) {
            failure =
                    "ran out of memory with a heap of " + (Runtime.getRuntime().maxMemory() >> 20) + " MB";
        }
        if (failure != null) {
            Timed none = new Timed(0, 0, 0, 0, 0, -1, 0);
            row(
                    bed,
                    null,
                    family.label(),
                    scenario,
                    shape,
                    size,
                    sources,
                    sinks,
                    otherNets,
                    0,
                    none,
                    0,
                    0,
                    "",
                    failure);
        }
    }

    /** The innermost frame that is not the JDK's or this test's: where the pipes were when the stack ran out. */
    private static String deepestPipeFrame(StackOverflowError error) {
        for (StackTraceElement frame : error.getStackTrace()) {
            String type = frame.getClassName();
            if (!type.startsWith("java.") && !type.startsWith("jdk.") && !type.contains(".expectations.")) {
                return type.substring(type.lastIndexOf('.') + 1) + "." + frame.getMethodName();
            }
        }
        return "no frame of the pipes";
    }

    private static long heapInUse() {
        Runtime runtime = Runtime.getRuntime();
        System.gc();
        return runtime.totalMemory() - runtime.freeMemory();
    }

    // ---- shapes ----

    private enum Shape {
        /** One straight line: every route is as long as it can be and a break in the middle halves the network. */
        TRUNK,
        /** A line with a side branch of four pipes at every fourth pipe: the way a base is usually piped. */
        COMB,
        /** A square mesh: every pipe has up to four neighbours, so there are many ways between any two points. */
        GRID;

        List<BlockPos> positions(int pipes) {
            List<BlockPos> positions = new ArrayList<>(pipes);
            switch (this) {
                case TRUNK -> {
                    for (int i = 0; i < pipes; i++) positions.add(ORIGIN.east(i));
                }
                case COMB -> {
                    for (int i = 0; i < pipes; i++) {
                        int unit = i / 8;
                        int part = i % 8;
                        positions.add(part < 4 ? ORIGIN.east(unit * 4 + part) : ORIGIN.add(unit * 4, 0, part - 3));
                    }
                }
                case GRID -> {
                    int side = (int) Math.ceil(Math.sqrt(pipes));
                    for (int i = 0; i < pipes; i++) positions.add(ORIGIN.add(i % side, 0, i / side));
                }
            }
            return positions;
        }
    }

    private enum Family {
        ENERGY,
        ITEM,
        FLUID;

        String label() {
            return name().toLowerCase(Locale.ROOT);
        }

        void place(PipeBed bed, BlockPos pos) {
            switch (this) {
                case ENERGY -> bed.cable(pos, VOLTAGE, 4096, 0);
                case ITEM -> bed.itemPipe(pos, 1024f);
                case FLUID -> bed.fluidPipe(pos, 1);
            }
        }
    }

    /**
     * Where {@code count} ends stand. On a trunk they are spread evenly, the second set halfway between the first; on
     * the other shapes they are scattered, the same way at every run, so that no two sizes line them up differently.
     */
    private static List<BlockPos> spread(Shape shape, List<BlockPos> pipes, int count, boolean second) {
        List<BlockPos> chosen = new ArrayList<>(count);
        if (shape == Shape.TRUNK) {
            int step = pipes.size() / count;
            for (int i = 0; i < count; i++) chosen.add(pipes.get(i * step + (second ? step / 2 : 0)));
            return chosen;
        }
        // an odd multiplier steps through every index of a power-of-two size once
        for (int i = 0; i < count; i++) {
            long index = Math.floorMod((2L * i + (second ? 1 : 0)) * 0x9E3779B1L + 7, (long) pipes.size());
            chosen.add(pipes.get((int) index));
        }
        return chosen;
    }

    // ---- energy and items: every source offers one ampere or one item a tick, every sink takes what reaches it ----

    /** A network in use: what its sources do each tick, and how much its sinks have had. */
    private record Rig(PipeBed bed, List<BlockPos> pipes, Runnable offer, LongSupplier delivered) {}

    private static Rig rig(PipeBeds.Named named, Family family, Shape shape, int size, int sources, int sinks) {
        PipeBed bed = named.make().get();
        List<BlockPos> pipes = shape.positions(size);
        for (BlockPos pos : pipes) family.place(bed, pos);
        List<BlockPos> from = sources == 0 ? List.of() : spread(shape, pipes, sources, false);
        List<BlockPos> to = sinks == 0 ? List.of() : spread(shape, pipes, sinks, true);
        for (BlockPos pos : from) bed.open(pos, EnumFacing.DOWN);
        if (family == Family.ENERGY) {
            List<EnergyLoad> loads = new ArrayList<>();
            for (BlockPos pos : to) loads.add(bed.attach(pos, EnumFacing.UP, new EnergyLoad(VOLTAGE, 1)));
            List<IEnergyContainer> faces = new ArrayList<>();
            for (BlockPos pos : from) {
                faces.add(bed.face(pos, EnumFacing.DOWN, GregtechCapabilities.CAPABILITY_ENERGY_CONTAINER));
            }
            return new Rig(
                    bed,
                    pipes,
                    () -> {
                        for (IEnergyContainer face : faces) {
                            face.acceptEnergyFromNetwork(EnumFacing.DOWN, VOLTAGE, OFFERED_AMPERES);
                        }
                    },
                    () -> loads.stream().mapToLong(load -> load.packets).sum());
        }
        if (family == Family.ITEM) {
            List<ItemBin> bins = new ArrayList<>();
            for (BlockPos pos : to) bins.add(bed.attach(pos, EnumFacing.UP, new ItemBin(64)));
            List<IItemHandler> faces = new ArrayList<>();
            for (BlockPos pos : from) {
                faces.add(bed.face(pos, EnumFacing.DOWN, CapabilityItemHandler.ITEM_HANDLER_CAPABILITY));
            }
            ItemStack one = new ItemStack(Blocks.COBBLESTONE, 1);
            return new Rig(
                    bed,
                    pipes,
                    () -> {
                        for (IItemHandler face : faces) face.insertItem(0, one.copy(), false);
                    },
                    () -> bins.stream().mapToLong(bin -> bin.received).sum());
        }
        return new Rig(bed, pipes, () -> {}, () -> 0);
    }

    private void carry(PipeBeds.Named named, Family family, Shape shape, int size, int sources, int sinks) {
        Rig rig = rig(named, family, shape, size, sources, sinks);
        int warmUp = 400;
        for (int i = 0; i < warmUp; i++) {
            rig.bed.tick();
            rig.offer.run();
        }
        long before = rig.delivered.getAsLong();
        Timed timed = time(rig.bed, 600, rig.offer);
        double delivered = (rig.delivered.getAsLong() - before) / 600.0;
        assertTrue(delivered > 0, family + " arrives on " + shape + " of " + size);
        String unit = family == Family.ENERGY ? "A" : "items";
        row(
                named,
                rig.bed,
                family.label(),
                "carry",
                shape,
                size,
                sources,
                sinks,
                0,
                warmUp,
                timed,
                family == Family.ENERGY ? sources * OFFERED_AMPERES : sources,
                delivered,
                unit,
                "");
    }

    // ---- fluid: a feed every 64 pipes, and for a flowing network a tap halfway between each pair ----

    private void fluid(PipeBeds.Named named, Shape shape, int size, String state) {
        PipeBed bed = named.make().get();
        List<BlockPos> pipes = shape.positions(size);
        for (BlockPos pos : pipes) Family.FLUID.place(bed, pos);
        int rating = bed.fluidRating(pipes.get(0));
        int ends = Math.max(1, size / 64);
        List<FluidFeed> feeds = new ArrayList<>();
        List<FluidTap> taps = new ArrayList<>();
        if (!state.equals("empty")) {
            for (BlockPos pos : spread(shape, pipes, ends, false)) {
                feeds.add(bed.attach(
                        pos, EnumFacing.DOWN, new FluidFeed(EnumFacing.UP, FluidRegistry.WATER, rating, false)));
            }
        }
        if (state.equals("flowing")) {
            for (BlockPos pos : spread(shape, pipes, ends, true)) {
                taps.add(bed.attach(pos, EnumFacing.UP, new FluidTap(Integer.MAX_VALUE, null)));
            }
        }
        int warmUp = state.equals("empty") ? 100 : 3000;
        for (int i = 0; i < warmUp; i++) bed.tick();
        long pushedBefore = feeds.stream().mapToLong(feed -> feed.pushed).sum();
        long receivedBefore = taps.stream().mapToLong(tap -> tap.received).sum();
        Timed timed = time(bed, 400, () -> {});
        double offered = (feeds.stream().mapToLong(feed -> feed.pushed).sum() - pushedBefore) / 400.0;
        double delivered = (taps.stream().mapToLong(tap -> tap.received).sum() - receivedBefore) / 400.0;
        if (state.equals("flowing")) assertTrue(delivered > 0, "fluid arrives on " + shape + " of " + size);
        String note = "held " + bed.fluidHeld() + " L; offered is what the pipes took from the feeds";
        row(
                named,
                bed,
                "fluid",
                state,
                shape,
                size,
                feeds.size(),
                taps.size(),
                0,
                warmUp,
                timed,
                offered,
                delivered,
                "L",
                note);
    }

    // ---- edits: break a pipe near the middle and put it back, on a network that is in use ----

    private void edit(PipeBeds.Named named, Family family, Shape shape, int size, int otherNets) {
        int ends = family == Family.FLUID ? 0 : 16;
        Rig rig = rig(named, family, shape, size, ends, ends);
        PipeBed bed = rig.bed;
        // other networks stand well away from the one edited
        for (int net = 0; net < otherNets; net++) {
            for (int i = 0; i < 4; i++) family.place(bed, new BlockPos(i, 80 + (net % 64) * 2, 64 + (net / 64) * 2));
        }
        // near the middle, and neither a source nor a sink
        Set<BlockPos> taken = new HashSet<>();
        if (ends > 0) {
            taken.addAll(spread(shape, rig.pipes, ends, false));
            taken.addAll(spread(shape, rig.pipes, ends, true));
        }
        int index = size / 2 + 1;
        while (taken.contains(rig.pipes.get(index))) index++;
        BlockPos middle = rig.pipes.get(index);
        int cycles = 15;
        long[] breaks = new long[cycles];
        long[] places = new long[cycles];
        long[] ticksAfter = new long[cycles * 2];
        int warmUp = 20;
        for (int i = 0; i < warmUp; i++) {
            bed.tick();
            rig.offer.run();
        }
        long deliveredBefore = rig.delivered.getAsLong();
        long readsBefore = reads(bed);
        for (int cycle = 0; cycle < cycles; cycle++) {
            long start = System.nanoTime();
            bed.breakPipe(middle);
            breaks[cycle] = System.nanoTime() - start;
            start = System.nanoTime();
            bed.tick();
            rig.offer.run();
            ticksAfter[cycle * 2] = System.nanoTime() - start;
            start = System.nanoTime();
            family.place(bed, middle);
            places[cycle] = System.nanoTime() - start;
            start = System.nanoTime();
            bed.tick();
            rig.offer.run();
            ticksAfter[cycle * 2 + 1] = System.nanoTime() - start;
        }
        double reads = (reads(bed) - readsBefore) / (cycles * 2.0);
        double delivered = (rig.delivered.getAsLong() - deliveredBefore) / (cycles * 2.0);
        if (ends > 0)
            assertTrue(delivered > 0, family + " still arrives while " + shape + " of " + size + " is edited");
        String kind = family.label();
        row(named, bed, kind, "break_pipe", shape, size, ends, ends, otherNets, warmUp, once(breaks, 0), 0, 0, "", "");
        row(named, bed, kind, "place_pipe", shape, size, ends, ends, otherNets, warmUp, once(places, 0), 0, 0, "", "");
        String unit = family == Family.ENERGY ? "A" : family == Family.ITEM ? "items" : "";
        String note = "the tick straight after each break and each place; tile reads cover the edits too";
        row(
                named,
                bed,
                kind,
                "tick_after_edit",
                shape,
                size,
                ends,
                ends,
                otherNets,
                warmUp,
                once(ticksAfter, reads),
                ends,
                delivered,
                unit,
                note);
    }

    // ---- saving the networks ----

    private void save(PipeBeds.Named named, Family family, Shape shape, int size) {
        PipeBed bed = named.make().get();
        for (BlockPos pos : shape.positions(size)) family.place(bed, pos);
        for (int i = 0; i < 20; i++) bed.tick();
        long[] times = new long[9];
        Map<String, NBTTagCompound> saved = null;
        for (int i = 0; i < times.length; i++) {
            long start = System.nanoTime();
            saved = bed.saveNetworks();
            times[i] = System.nanoTime() - start;
        }
        long bytes = 0;
        for (NBTTagCompound tag : saved.values()) bytes += size(tag);
        String kind = family.label();
        row(named, bed, kind, "save", shape, size, 0, 0, 0, 20, once(times, 0), 0, bytes, "bytes", "uncompressed size");
    }

    private static long size(NBTTagCompound tag) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            CompressedStreamTools.write(tag, out);
        } catch (IOException impossible) {
            throw new IllegalStateException(impossible);
        }
        return bytes.size();
    }

    // ---- timing ----

    private record Timed(int count, long mean, long median, long p99, long max, long worstTickMod200, double reads) {}

    /** Times {@code ticks} world ticks, each followed by what the sources do in it. */
    private static Timed time(PipeBed bed, int ticks, Runnable sources) {
        long[] times = new long[ticks];
        long worst = -1;
        long worstAt = 0;
        long readsBefore = reads(bed);
        for (int i = 0; i < ticks; i++) {
            long start = System.nanoTime();
            bed.tick();
            sources.run();
            times[i] = System.nanoTime() - start;
            if (times[i] > worst) {
                worst = times[i];
                worstAt = bed.time() % 200;
            }
        }
        double reads = (reads(bed) - readsBefore) / (double) ticks;
        Timed sorted = once(times, reads);
        return new Timed(ticks, sorted.mean, sorted.median, sorted.p99, sorted.max, worstAt, reads);
    }

    private static Timed once(long[] times, double reads) {
        long[] sorted = times.clone();
        Arrays.sort(sorted);
        long sum = 0;
        for (long time : sorted) sum += time;
        return new Timed(
                sorted.length,
                sum / sorted.length,
                sorted[sorted.length / 2],
                sorted[Math.min(sorted.length - 1, (int) Math.ceil(sorted.length * 0.99) - 1)],
                sorted[sorted.length - 1],
                -1,
                reads);
    }

    private static long reads(PipeBed bed) {
        return bed.internals().getOrDefault("world_tile_reads", 0L);
    }

    private void row(
            PipeBeds.Named named,
            PipeBed bed,
            String family,
            String scenario,
            Shape shape,
            int pipes,
            int sources,
            int sinks,
            int otherNets,
            int warmUp,
            Timed timed,
            double offered,
            double delivered,
            String unit,
            String note) {
        // what the network and everything it has cached hold, taken once a case while the bed is still in use
        if (heapHeld < 0 && bed != null) {
            heapHeld = Math.max(0, heapInUse() - heapBefore);
            Reference.reachabilityFence(bed);
        }
        if (!recording) return;
        String line = String.join(
                "\t",
                named.name(),
                family,
                scenario,
                shape.name().toLowerCase(Locale.ROOT),
                Integer.toString(pipes),
                Integer.toString(sources),
                Integer.toString(sinks),
                Integer.toString(otherNets),
                Integer.toString(warmUp),
                Integer.toString(timed.count),
                Long.toString(timed.mean),
                Long.toString(timed.median),
                Long.toString(timed.p99),
                Long.toString(timed.max),
                Long.toString(timed.worstTickMod200),
                String.format(Locale.ROOT, "%.1f", timed.reads),
                String.format(Locale.ROOT, "%.3f", offered),
                String.format(Locale.ROOT, "%.3f", delivered),
                bed == null ? "" : String.format(Locale.ROOT, "%.1f", heapHeld / 1048576.0),
                unit,
                note);
        try {
            Files.write(OUT, List.of(line), StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
