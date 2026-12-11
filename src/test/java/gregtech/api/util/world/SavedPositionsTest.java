package gregtech.api.util.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagLong;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

class SavedPositionsTest {

    private static final BlockPos HIGH = new BlockPos(-70001, 3000, 12);
    private static final BlockPos LOW = new BlockPos(5, -2500, -70001);
    private static final BlockPos PLAIN = new BlockPos(-17, 64, 300);

    @Test
    void aPositionBeyondWhatOneNumberHoldsIsReadBackAsItWasSaved() {
        // the reason for the three numbers: packed, these come back at other heights
        assertNotEquals(HIGH, BlockPos.fromLong(HIGH.toLong()));
        assertNotEquals(LOW, BlockPos.fromLong(LOW.toLong()));

        NBTTagCompound tag = new NBTTagCompound();
        SavedPositions.write(tag, "High", HIGH);
        SavedPositions.write(tag, "Low", LOW);

        assertEquals(HIGH, SavedPositions.read(tag, "High"));
        assertEquals(LOW, SavedPositions.read(tag, "Low"));
        assertTrue(SavedPositions.has(tag, "High"));
        assertFalse(SavedPositions.has(tag, "Other"));
    }

    @Test
    void aPositionAnOlderSavePackedIntoOneNumberIsStillRead() {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setLong("Pos", PLAIN.toLong());

        assertTrue(SavedPositions.has(tag, "Pos"));
        assertEquals(PLAIN, SavedPositions.read(tag, "Pos"));
    }

    @Test
    void manyPositionsKeepTheirOrderAndTheirHeights() {
        List<BlockPos> positions = Arrays.asList(HIGH, PLAIN, LOW);
        NBTTagCompound tag = new NBTTagCompound();
        SavedPositions.writeAll(tag, "All", positions);

        assertEquals(positions, SavedPositions.readAll(tag, "All"));
        assertTrue(SavedPositions.readAll(tag, "None").isEmpty());
    }

    @Test
    void positionsAnOlderSaveListedAsPackedNumbersAreStillRead() {
        NBTTagList list = new NBTTagList();
        list.appendTag(new NBTTagLong(PLAIN.toLong()));
        list.appendTag(new NBTTagLong(PLAIN.up().toLong()));
        NBTTagCompound tag = new NBTTagCompound();
        tag.setTag("All", list);

        assertEquals(Arrays.asList(PLAIN, PLAIN.up()), SavedPositions.readAll(tag, "All"));
    }
}
