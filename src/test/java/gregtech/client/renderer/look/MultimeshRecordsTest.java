package gregtech.client.renderer.look;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.common.multimesh.MultimeshRecord;
import gregtech.core.network.packets.PacketMultimeshes.Change;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

/** Which holds a client has as records come and its cubes come and go. */
class MultimeshRecordsTest {

    private static final BlockPos AT = new BlockPos(5, 64, 5);
    private static final BlockPos HOME = new BlockPos(0, 4, 0);
    private static final BlockPos NEXT = new BlockPos(0, 4, 1);

    private final Map<Long, MultimeshHold> holds = new HashMap<>();
    private final Set<BlockPos> loaded = new HashSet<>(Set.of(HOME, NEXT));
    private final Set<ResourceLocation> known = new HashSet<>(Set.of(new ResourceLocation("gregtech:a")));
    private final MultimeshRecords records =
            new MultimeshRecords(holds::put, holds::remove, loaded::contains, known::contains);

    @Test
    void aRecordIsHeldAndTheLastOfAnIdStands() {
        records.apply(List.of(put(1, 2, "gregtech:a")));
        assertEquals(
                new MultimeshHold(
                        AT,
                        EnumFacing.NORTH,
                        EnumFacing.NORTH,
                        false,
                        new ResourceLocation("gregtech:a"),
                        2,
                        Map.of("left", "coil")),
                holds.get(1L));

        // twice, and then another in its place
        records.apply(List.of(put(1, 2, "gregtech:a"), put(1, 3, "gregtech:a")));
        assertEquals(1, records.size());
        assertEquals(3, holds.get(1L).count());
    }

    @Test
    void removalsComeInAnyOrder() {
        records.apply(List.of(new Change(9, null)));
        assertTrue(holds.isEmpty());

        records.apply(List.of(put(1, 2, "gregtech:a"), put(2, 2, "gregtech:a")));
        records.apply(List.of(new Change(1, null), new Change(1, null)));
        assertEquals(Set.of(2L), holds.keySet());
        records.apply(List.of(new Change(2, null), put(2, 4, "gregtech:a")));
        assertEquals(4, holds.get(2L).count());
    }

    @Test
    void aHoldGoesWithTheLastCubeOfItsMachine() {
        records.apply(List.of(put(1, 2, "gregtech:a")));
        loaded.remove(HOME);
        records.dropLeft();
        assertEquals(Set.of(1L), holds.keySet(), "a cube of the machine is left");

        loaded.remove(NEXT);
        records.dropLeft();
        assertTrue(holds.isEmpty());
        assertEquals(0, records.size());
    }

    @Test
    void aCubeThatGoesAndComesBackInOneTickStillTakesARecordWithIt() {
        records.apply(List.of(put(1, 2, "gregtech:a")));
        records.unloading(HOME::equals);
        assertEquals(Set.of(1L), holds.keySet(), "a cube of the machine is left");

        // the other cube went before, unnoticed so far; the one going now still counts as loaded
        loaded.remove(NEXT);
        records.unloading(HOME::equals);
        assertTrue(holds.isEmpty());
        assertEquals(0, records.size());
    }

    @Test
    void aCubeOfNoMachineDropsNothing() {
        records.apply(List.of(put(1, 2, "gregtech:a")));
        loaded.clear();
        records.unloading(new BlockPos(9, 9, 9)::equals);
        assertEquals(Set.of(1L), holds.keySet());
    }

    @Test
    void aModelTheClientLacksIsHeldForWhenItIsThere() {
        records.apply(List.of(put(1, 2, "gregtech:other")));
        assertEquals(new ResourceLocation("gregtech:other"), holds.get(1L).model());
        records.dropLeft();
        assertEquals(1, records.size());
    }

    @Test
    void aWorldThatUnloadsIsForgotten() {
        records.apply(List.of(put(1, 2, "gregtech:a")));
        records.forget();
        assertEquals(0, records.size());
    }

    private static Change put(long id, int count, String model) {
        return new Change(
                id,
                new MultimeshRecord(
                        AT,
                        EnumFacing.NORTH,
                        EnumFacing.NORTH,
                        false,
                        count,
                        model,
                        Map.of("left", "coil"),
                        Set.of(HOME, NEXT)));
    }
}
