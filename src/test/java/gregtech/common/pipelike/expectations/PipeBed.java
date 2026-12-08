package gregtech.common.pipelike.expectations;

import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.common.capabilities.Capability;

/**
 * A world with pipes in it, described without naming a pipe class. Expectations and scale experiments are written
 * against this interface and against the capabilities another mod sees on a pipe's face, so they hold for any pipe
 * implementation that can stand behind a bed. {@link CurrentPipeBed} is the bed for today's implementation.
 */
interface PipeBed {

    /**
     * A change to what a pipe's neighbours can expect that was decided on and given a name. A bed says which of them
     * its pipes have; an expectation that a revision changes asserts the old figures for a bed without it and the new
     * ones for a bed with it.
     */
    enum Revision {
        /**
         * Where pipes form a mesh, a route is the cheapest one: for cables the one that loses least, for item pipes
         * the least reluctant, with the fewest pipes among equals. Before, cables took whichever winding way the
         * network's walk happened to take, and item pipes the way with the fewest pipes however reluctant. Machines
         * and inventories are also served in the order of what their routes cost, where before, among equals, it was
         * the order the walk met them; of those whose routes cost the same and cross as many pipes, the one whose
         * pipe stands at the lesser position (x, then y, then z) is served first, and on one pipe the one at the
         * lesser face.
         */
        LEAST_COST_ROUTES,
        /**
         * What a cable reads of amperes and volts is the average over the last twenty ticks, whenever it is read.
         * Before, a reading also depended on when that cable had last been read or crossed: left alone for more than
         * a tick, it could go on showing current that had stopped over a second ago.
         */
        READINGS_ARE_TRUE_AVERAGES,
        /**
         * When a machine or an inventory changes the network while taking its share of what one call offers, the rest
         * of that call follows the routes as they are after the change. Before, it went on down the routes as they
         * were when the call began, and so could deliver across a gap made during it. Sharing a stack evenly among
         * inventories is as it was: the inventories are those reached when the insert began.
         */
        CALLS_FOLLOW_CHANGES_MADE_DURING_THEM
    }

    /** The named revisions this bed's pipes have; none for the pipes as they were. */
    default Set<Revision> revisions() {
        return Set.of();
    }

    /** A fluid pipe: {@code channels} is how many different fluids it carries at once (1, 4 or 9). */
    void fluidPipe(BlockPos pos, int channels);

    /** An item pipe: its rating is {@code stacksPerSecond} stacks of 64 items a second. */
    default void itemPipe(BlockPos pos, float stacksPerSecond) {
        itemPipe(pos, stacksPerSecond, 1);
    }

    /**
     * An item pipe that also says how reluctant items are to cross it: a route's reluctance is the sum over its pipes,
     * and the least reluctant route is served first. An ordinary pipe has 1; a restrictive pipe has much more.
     */
    void itemPipe(BlockPos pos, float stacksPerSecond, int reluctance);

    /** A cable rated for {@code voltage} and {@code amperage}, losing {@code lossPerBlock} volts a block. */
    void cable(BlockPos pos, long voltage, int amperage, int lossPerBlock);

    /** The same conductor without insulation: overheated it burns, where a cable first loses its insulation. */
    void wire(BlockPos pos, long voltage, int amperage, int lossPerBlock);

    /**
     * A laser pipe. A line of them holds nothing: what a machine asks of one end is answered, during the call, by
     * the machine at the other end. A laser line runs straight.
     */
    void laserPipe(BlockPos pos);

    /**
     * An optical pipe: as a laser pipe, for data and computation. Its line may turn corners, and joins no more than
     * two neighbours.
     */
    void opticalPipe(BlockPos pos);

    /** Whether a laser or optical pipe glows, as its line does for a while after a machine answered through it. */
    boolean lit(BlockPos pipe);

    /** Puts a foreign tile, such as a machine or a tank of another mod, into the world. */
    void endpoint(BlockPos pos, TileEntity tile);

    /** Opens the pipe's face towards whatever stands on that side, as a player joining a pipe to a machine does. */
    void open(BlockPos pipe, EnumFacing side);

    /** Closes the pipe's face, as a player's wrench does. A cover fitted to the face stays. */
    void close(BlockPos pipe, EnumFacing side);

    /**
     * Blocks the pipe's face, as a player's wrench does while sneaking: the face stays open, and the pipe takes
     * nothing in through it.
     */
    void block(BlockPos pipe, EnumFacing side);

    /** Paints the pipe a colour, as a spray can does. */
    void paint(BlockPos pipe, int colour);

    /** What another mod gets when it asks the pipe at {@code pipe} for a capability on {@code side}. */
    <T> T face(BlockPos pipe, EnumFacing side, Capability<T> capability);

    /** Something fitted to a pipe's face that lets nothing through while it is closed. */
    interface Gate {

        void close(boolean closed);
    }

    /** Fits a shutter to a pipe's face. It is open until closed. */
    Gate shutter(BlockPos pipe, EnumFacing side);

    /** Which of the items crossing a pipe's face a filter fitted there looks at. */
    enum FilterWay {
        /** Those coming into the pipe through the face. */
        INTO_PIPE,
        /** Those leaving the pipe through the face. */
        OUT_OF_PIPE,
        BOTH
    }

    /** Fits an item filter to a pipe's face: of the items it looks at, only those {@code allows} accepts pass. */
    void itemFilter(BlockPos pipe, EnumFacing side, FilterWay way, Predicate<ItemStack> allows);

    /** How a conveyor that puts items into a pipe shares them among the inventories the pipe reaches. */
    enum Sharing {
        /** All to the first inventory that takes them, the next only for what is left. */
        FIRST_THAT_TAKES,
        /** Each insert shared out evenly among the inventories. */
        EVENLY_EACH_TIME,
        /** Shared out so that over time every inventory has had the same. */
        EVENLY_OVER_TIME
    }

    /** Fits a conveyor to a pipe's face that takes items into the pipe; what is inserted at that face goes through it. */
    void conveyor(BlockPos pipe, EnumFacing side, Sharing sharing);

    /** Removes the pipe, as breaking its block does. */
    void breakPipe(BlockPos pos);

    /**
     * Whether the pipe placed at {@code pos} still stands as placed: not broken, burned or stripped of insulation. A
     * bed need not carry on with what the game puts in a pipe's place, so nothing is expected of that position after.
     */
    boolean intact(BlockPos pos);

    /** Degrees the cable at {@code pos} stands above its resting temperature. */
    int cableHeat(BlockPos pos);

    /**
     * What a meter held to a cable shows, and what a bare wire's shock is worked out from.
     *
     * @param amperes the amperes that crossed the cable, averaged over the last second
     * @param volts   the voltages of the packets that crossed it, each as it was at this cable, summed, averaged over
     *                the last second
     * @param peak    the highest voltage a packet had at this cable in this tick so far
     */
    record CableReading(double amperes, double volts, long peak) {}

    CableReading cableReading(BlockPos pos);

    /** Runs one world tick: time advances, {@link Ticked} endpoints see the new tick, then every pipe ticks. */
    void tick();

    long time();

    /** Fluid a fluid pipe passes in one tick on one channel, in litres. */
    int fluidRating(BlockPos pipe);

    /** Fluid held inside all fluid pipes of the bed, in litres. */
    long fluidHeld();

    /** Items an item pipe passes in one second. */
    int itemRating(BlockPos pipe);

    /** The saved form of every pipe network of the bed, one entry per pipe family. */
    Map<String, NBTTagCompound> saveNetworks();

    /** Counters of the implementation behind the bed, for experiments only; an expectation never reads them. */
    Map<String, Long> internals();

    /** An endpoint that needs to know when a new tick starts, for example to reset what it accepts per tick. */
    interface Ticked {

        void newTick(long tick);
    }

    /** Places {@code count} fluid pipes in a row from {@code from} towards {@code direction}. */
    default void fluidLine(BlockPos from, EnumFacing direction, int count, int channels) {
        for (int i = 0; i < count; i++) fluidPipe(from.offset(direction, i), channels);
    }

    default void itemLine(BlockPos from, EnumFacing direction, int count, float stacksPerSecond) {
        for (int i = 0; i < count; i++) itemPipe(from.offset(direction, i), stacksPerSecond);
    }

    default void wireLine(BlockPos from, EnumFacing direction, int count, long voltage, int amperage, int loss) {
        for (int i = 0; i < count; i++) wire(from.offset(direction, i), voltage, amperage, loss);
    }

    default void laserLine(BlockPos from, EnumFacing direction, int count) {
        for (int i = 0; i < count; i++) laserPipe(from.offset(direction, i));
    }

    default void opticalLine(BlockPos from, EnumFacing direction, int count) {
        for (int i = 0; i < count; i++) opticalPipe(from.offset(direction, i));
    }

    default void cableLine(BlockPos from, EnumFacing direction, int count, long voltage, int amperage, int loss) {
        for (int i = 0; i < count; i++) cable(from.offset(direction, i), voltage, amperage, loss);
    }

    /** Puts {@code tile} beside the pipe on {@code side} and opens the pipe's face to it. */
    default <E extends TileEntity> E attach(BlockPos pipe, EnumFacing side, E tile) {
        endpoint(pipe.offset(side), tile);
        open(pipe, side);
        return tile;
    }
}
