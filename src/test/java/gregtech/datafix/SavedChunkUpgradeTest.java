package gregtech.datafix;

import static org.junit.jupiter.api.Assertions.assertEquals;

import gregtech.Bootstrap;
import gregtech.api.GTValues;
import gregtech.api.GregTechAPI;
import gregtech.api.block.machines.BlockMachine;
import gregtech.api.metatileentity.MetaTileEntity;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.datafix.DataFixer;
import net.minecraft.util.datafix.FixTypes;
import net.minecraft.world.chunk.NibbleArray;
import net.minecraftforge.common.util.CompoundDataFixer;
import net.minecraftforge.registries.GameData;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Runs chunks saved by an earlier GregTech data version through every registered fix, as the game does when it loads
 * them.
 */
class SavedChunkUpgradeTest {

    private static final int GAME_DATA_VERSION = 1343;
    private static final String MACHINE = "gregtech:hull.lv";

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
    void machineOfAnInstalledModGetsTheBlockOfItsRegistry() {
        NBTTagCompound chunk = chunk(0, machineTile(MACHINE, 3, 64, 5));

        NBTTagCompound section = fixer().process(FixTypes.CHUNK, chunk)
                .getCompoundTag("Level")
                .getTagList("Sections", 10)
                .getCompoundTagAt(0);

        assertEquals(machineState(), stateAt(section, 3, 64, 5));
        assertEquals(7, stateAt(section, 4, 64, 5) >> 4, "the block beside the machine is left as it was");
    }

    @Test
    void machineOfACubeGetsTheBlockOfItsRegistryAtAnyHeight() {
        // a cube names its place by x, y and z, and its one section carries no height
        for (int cubeY : new int[] {-40, -1, 0, 4, 19}) {
            int x = (2 << 4) + 3, y = (cubeY << 4) + 9, z = (-5 << 4) + 5;
            NBTTagCompound cube = cube(0, 2, cubeY, -5, machineTile(MACHINE, x, y, z));

            NBTTagCompound section = fixer().process(FixTypes.CHUNK, cube)
                    .getCompoundTag("Level")
                    .getTagList("Sections", 10)
                    .getCompoundTagAt(0);

            assertEquals(machineState(), stateAt(section, x, y, z), "cube at height " + cubeY);
            assertEquals(7, stateAt(section, x + 1, y, z) >> 4, "the block beside the machine is left as it was");
        }
    }

    @Test
    void currentCubeIsNotFixedAgain() {
        NBTTagCompound cube =
                cube(GTDataVersion.currentVersion().ordinal(), 2, -3, 1, machineTile(MACHINE, 35, -39, 23));

        NBTTagCompound section = fixer().process(FixTypes.CHUNK, cube)
                .getCompoundTag("Level")
                .getTagList("Sections", 10)
                .getCompoundTagAt(0);

        assertEquals(7, stateAt(section, 35, -39, 23) >> 4);
    }

    @Test
    void columnOfACubicWorldPassesThroughUnchanged() {
        // the column of a cubic world holds no sections and no block entities, only its place
        NBTTagCompound column = new NBTTagCompound();
        column.setInteger("DataVersion", GAME_DATA_VERSION);
        NBTTagCompound forgeVersions = new NBTTagCompound();
        forgeVersions.setInteger(GTValues.MODID, 0);
        column.setTag("ForgeDataVersion", forgeVersions);
        NBTTagCompound level = new NBTTagCompound();
        level.setInteger("x", 2);
        level.setInteger("z", 1);
        column.setTag("Level", level);
        NBTTagCompound before = column.copy();

        assertEquals(before, fixer().process(FixTypes.CHUNK, column));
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

    /** The cube at a place of a cubic world saved at GregTech data version {@code version}, of stone id 7. */
    private static NBTTagCompound cube(int version, int cubeX, int cubeY, int cubeZ, NBTTagCompound... tiles) {
        NBTTagCompound cube = chunk(version, tiles);
        NBTTagCompound level = cube.getCompoundTag("Level");
        level.removeTag("xPos");
        level.removeTag("zPos");
        level.setInteger("x", cubeX);
        level.setInteger("y", cubeY);
        level.setInteger("z", cubeZ);
        level.getTagList("Sections", 10).getCompoundTagAt(0).removeTag("Y");
        return cube;
    }

    /** The id of the block state a section holds at a place of the world. */
    private static int stateAt(NBTTagCompound section, int x, int y, int z) {
        int index = sectionIndex(x, y, z);
        int id = (section.getByteArray("Blocks")[index] & 0xFF) << 4
                | new NibbleArray(section.getByteArray("Data")).getFromIndex(index);
        if (section.hasKey("Add", 7)) {
            id |= new NibbleArray(section.getByteArray("Add")).getFromIndex(index) << 12;
        }
        return id;
    }

    /** The id of the block state the machine {@link #MACHINE} stands as. */
    private static int machineState() {
        MetaTileEntity machine =
                GregTechAPI.mteManager.getRegistry(GTValues.MODID).getObject(new ResourceLocation(MACHINE));
        return GameData.getBlockStateIDMap()
                .get(machine.getBlock().getDefaultState().withProperty(BlockMachine.OPAQUE, machine.isOpaqueCube()));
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
