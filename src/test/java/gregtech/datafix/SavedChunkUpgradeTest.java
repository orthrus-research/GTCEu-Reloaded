package gregtech.datafix;

import static org.junit.jupiter.api.Assertions.assertEquals;

import gregtech.Bootstrap;
import gregtech.api.GTValues;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.datafix.DataFixer;
import net.minecraft.util.datafix.FixTypes;
import net.minecraftforge.common.util.CompoundDataFixer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Runs chunks saved by an earlier GregTech data version through every registered fix, as the game does when it loads
 * them.
 */
class SavedChunkUpgradeTest {

    private static final int GAME_DATA_VERSION = 1343;

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
    }

    @Test
    void machineOfAModNoLongerInstalledKeepsItsChunkLoadable() {
        NBTTagCompound machine = machineTile("removedaddon:press", 3, 64, 5);
        machine.getCompoundTag("MetaTileEntity").setInteger("Progress", 17);
        NBTTagCompound chunk = chunk(3, machine);

        NBTTagCompound fixed = fixer().process(FixTypes.CHUNK, chunk);

        NBTTagList tiles = fixed.getCompoundTag("Level").getTagList("TileEntities", 10);
        assertEquals(1, tiles.tagCount());
        NBTTagCompound kept = tiles.getCompoundTagAt(0);
        assertEquals("removedaddon:press", kept.getString("MetaId"));
        assertEquals(17, kept.getCompoundTag("MetaTileEntity").getInteger("Progress"));
        // its block is left as it was, for the mod to read again once it is back
        assertEquals(
                7,
                fixed.getCompoundTag("Level")
                        .getTagList("Sections", 10)
                        .getCompoundTagAt(0)
                        .getByteArray("Blocks")[sectionIndex(3, 64, 5)]);
    }

    @Test
    void machineNamedInATurkishLocaleGetsItsNameBack() {
        // made with "IV".toLowerCase() in a Turkish locale
        NBTTagCompound chunk = chunk(3, machineTile("gregtech:hull.\u0131v", 1, 64, 1));
        chunk.getCompoundTag("Level")
                .getTagList("TileEntities", 10)
                .appendTag(machineTile("gregtech:transformer.hi_amp.u\u0131v", 2, 64, 1));

        NBTTagList tiles =
                fixer().process(FixTypes.CHUNK, chunk).getCompoundTag("Level").getTagList("TileEntities", 10);

        assertEquals("gregtech:hull.iv", tiles.getCompoundTagAt(0).getString("MetaId"));
        assertEquals(
                "gregtech:transformer.hi_amp.uiv", tiles.getCompoundTagAt(1).getString("MetaId"));
    }

    @Test
    void anotherModsDotlessNameIsLeftToThatMod() {
        NBTTagCompound chunk = chunk(3, machineTile("addon:press.\u0131v", 1, 64, 1));
        NBTTagList tiles =
                fixer().process(FixTypes.CHUNK, chunk).getCompoundTag("Level").getTagList("TileEntities", 10);
        assertEquals("addon:press.\u0131v", tiles.getCompoundTagAt(0).getString("MetaId"));
    }

    @Test
    void currentChunkIsNotFixedAgain() {
        NBTTagCompound chunk =
                chunk(GTDataVersion.currentVersion().ordinal(), machineTile("removedaddon:press", 0, 0, 0));
        NBTTagCompound fixed = fixer().process(FixTypes.CHUNK, chunk);
        assertEquals(
                1, fixed.getCompoundTag("Level").getTagList("TileEntities", 10).tagCount());
    }

    private static CompoundDataFixer fixer() {
        CompoundDataFixer fixer = new CompoundDataFixer(new DataFixer(GAME_DATA_VERSION));
        GTDataFixers.registerWalkers(fixer);
        GTDataFixers.registerFixes(fixer);
        return fixer;
    }

    /** A chunk at 0, 0 saved at GregTech data version {@code version}, its first section of stone id 7. */
    private static NBTTagCompound chunk(int version, NBTTagCompound... tiles) {
        NBTTagCompound chunk = new NBTTagCompound();
        chunk.setInteger("DataVersion", GAME_DATA_VERSION);
        NBTTagCompound forgeVersions = new NBTTagCompound();
        forgeVersions.setInteger(GTValues.MODID, version);
        chunk.setTag("ForgeDataVersion", forgeVersions);

        NBTTagCompound level = new NBTTagCompound();
        level.setInteger("xPos", 0);
        level.setInteger("zPos", 0);
        NBTTagList tileList = new NBTTagList();
        for (NBTTagCompound tile : tiles) tileList.appendTag(tile);
        level.setTag("TileEntities", tileList);
        NBTTagCompound section = new NBTTagCompound();
        section.setByte("Y", (byte) 4);
        byte[] blocks = new byte[4096];
        java.util.Arrays.fill(blocks, (byte) 7);
        section.setByteArray("Blocks", blocks);
        section.setByteArray("Data", new byte[2048]);
        NBTTagList sections = new NBTTagList();
        sections.appendTag(section);
        level.setTag("Sections", sections);
        chunk.setTag("Level", level);
        return chunk;
    }

    private static NBTTagCompound machineTile(String metaId, int x, int y, int z) {
        NBTTagCompound tile = new NBTTagCompound();
        tile.setString("id", "gregtech:machine");
        tile.setInteger("x", x);
        tile.setInteger("y", y);
        tile.setInteger("z", z);
        tile.setString("MetaId", metaId);
        tile.setTag("MetaTileEntity", new NBTTagCompound());
        return tile;
    }

    private static int sectionIndex(int x, int y, int z) {
        return (y & 15) << 8 | (z & 15) << 4 | (x & 15);
    }
}
