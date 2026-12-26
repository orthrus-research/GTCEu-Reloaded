package gregtech.api.metatileentity.multiblock;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.Bootstrap;
import gregtech.api.GregTechAPI;
import gregtech.api.block.IHeatingCoilBlockStats;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntityHolder;
import gregtech.api.util.GTUtility;
import gregtech.api.util.RelativeDirection;
import gregtech.api.util.world.DummyWorld;
import gregtech.common.blocks.BlockWireCoil;
import gregtech.common.metatileentities.multi.electric.MetaTileEntityElectricBlastFurnace;
import gregtech.common.metatileentities.multi.multiblockpart.MetaTileEntityEnergyHatch;
import gregtech.common.metatileentities.multi.multiblockpart.MetaTileEntityItemBus;
import gregtech.common.metatileentities.multi.multiblockpart.MetaTileEntityMufflerHatch;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.items.IItemHandlerModifiable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * A multiblock stands in more than one part of the world, and the parts are loaded and unloaded apart. Where one
 * is unloaded the structure is not broken: it is set aside, with the work it was doing, and neither looks into the
 * unloaded part nor hands anything to what was there. When the part is back, the structure forms on what loaded and
 * goes on.
 */
class MultiblockWhereTheWorldUnloadsTest {

    private static final String[][] LAYOUT = {
        {"XXX", "CCC", "CCC", "XXX"}, {"XXX", "C#C", "C#C", "XMX"}, {"XSX", "CCC", "CCC", "XXX"}
    };

    private static final List<MultiblockAbility<?>> added = new ArrayList<>();
    private static IHeatingCoilBlockStats oldCoil;

    private Scene world;
    private MetaTileEntityElectricBlastFurnace furnace;
    private BlockPos energyPos, inputPos, outputPos, casingPos;
    /** Stands for a controller of another mod that takes the word of its unloading and does nothing with it. */
    private boolean controllerLetsNothingGo;

    @BeforeAll
    static void setup() {
        Bootstrap.perform();
        for (var ability : new MultiblockAbility<?>[] {
            MultiblockAbility.IMPORT_ITEMS,
            MultiblockAbility.IMPORT_FLUIDS,
            MultiblockAbility.EXPORT_ITEMS,
            MultiblockAbility.EXPORT_FLUIDS,
            MultiblockAbility.INPUT_ENERGY,
            MultiblockAbility.MAINTENANCE_HATCH,
            MultiblockAbility.MUFFLER_HATCH
        }) {
            if (!MultiblockAbility.REGISTRY.containsKey(ability)) {
                MultiblockAbility.REGISTRY.put(ability, Collections.emptyList());
                added.add(ability);
            }
        }
        oldCoil =
                GregTechAPI.HEATING_COILS.put(Blocks.GOLD_BLOCK.getDefaultState(), BlockWireCoil.CoilType.CUPRONICKEL);
    }

    @AfterAll
    static void restore() {
        for (var ability : added) MultiblockAbility.REGISTRY.remove(ability);
        if (oldCoil == null) GregTechAPI.HEATING_COILS.remove(Blocks.GOLD_BLOCK.getDefaultState());
        else GregTechAPI.HEATING_COILS.put(Blocks.GOLD_BLOCK.getDefaultState(), oldCoil);
    }

    @BeforeEach
    void build() {
        world = new Scene();
        furnace = new MetaTileEntityElectricBlastFurnace(GTUtility.gregtechId("unloading_ebf")) {

            @Override
            protected IBlockState getCasingState() {
                return Blocks.IRON_BLOCK.getDefaultState();
            }

            @Override
            public boolean hasMaintenanceMechanics() {
                return false;
            }

            @Override
            public void onOwnPartUnloading() {
                if (!controllerLetsNothingGo) super.onOwnPartUnloading();
            }
        };
        // the layout is laid out for a pattern checked towards the north, which is the back of the controller
        furnace.setFrontFacing(EnumFacing.SOUTH);
        for (int z = 0; z < LAYOUT.length; z++) {
            for (int y = 0; y < LAYOUT[z].length; y++) {
                for (int x = 0; x < LAYOUT[z][y].length(); x++) {
                    char symbol = LAYOUT[z][y].charAt(x);
                    BlockPos pos = position(x, y, z);
                    if (symbol == 'S') world.put(pos, furnace);
                    else if (symbol == 'M')
                        world.put(pos, new MetaTileEntityMufflerHatch(GTUtility.gregtechId("unloading_muffler"), 1));
                    else if (symbol == 'C') world.put(pos, Blocks.GOLD_BLOCK.getDefaultState());
                    else if (symbol == 'X') world.put(pos, Blocks.IRON_BLOCK.getDefaultState());
                }
            }
        }
        energyPos = position(0, 0, 0);
        inputPos = position(1, 0, 0);
        outputPos = position(2, 0, 0);
        casingPos = position(0, 3, 0);
        world.put(energyPos, new MetaTileEntityEnergyHatch(GTUtility.gregtechId("unloading_energy"), 1, 2, false));
        world.put(inputPos, new MetaTileEntityItemBus(GTUtility.gregtechId("unloading_input"), 1, false));
        world.put(outputPos, new MetaTileEntityItemBus(GTUtility.gregtechId("unloading_output"), 1, true));
        furnace.reinitializeStructurePattern();
        furnace.checkStructurePattern();
        assertTrue(
                furnace.isStructureFormed(),
                () -> "the furnace forms where everything is loaded: "
                        + (furnace.structurePattern.getError() == null
                                ? "no error, metUnloaded " + furnace.structurePattern.metUnloaded()
                                : furnace.structurePattern.getError().getPos() + " "
                                        + furnace.structurePattern
                                                .getError()
                                                .getClass()
                                                .getSimpleName()));
        work(40, 100);
        world.unloadedReads = 0;
    }

    @Test
    void aHatchWhoseCubeUnloadsSetsTheStructureAsideAndTheWorkIsKept() {
        MetaTileEntity energy = world.machine(energyPos);
        world.unload(outputPos::equals);

        assertFalse(furnace.isStructureFormed(), "a structure with a part out of the world does not go on working");
        assertEquals(40, furnace.getRecipeMapWorkable().getProgress(), "the recipe keeps its progress");
        assertEquals(100, furnace.getRecipeMapWorkable().getMaxProgress());
        assertTrue(furnace.getAbilities(MultiblockAbility.EXPORT_ITEMS).isEmpty(), "the hatch that left is let go");
        assertFalse(((IMultiblockPart) energy).isAttachedToMultiBlock(), "and so is every other part");
    }

    @Test
    void aStructureSetAsideDoesNotLookIntoWhatIsNotLoaded() {
        world.unload(outputPos::equals);
        for (int i = 0; i < 5; i++) furnace.checkStructurePattern();

        assertEquals(0, world.unloadedReads, "a check reads nothing where the world is not loaded");
        assertFalse(furnace.isStructureFormed());
        assertEquals(40, furnace.getRecipeMapWorkable().getProgress());
    }

    @Test
    void whenTheCubeIsBackTheStructureFormsOnTheHatchThatLoadedAndGoesOn() {
        MetaTileEntity left = world.machine(outputPos);
        world.unload(outputPos::equals);
        furnace.checkStructurePattern();
        world.loadAnew();
        MetaTileEntity back = world.machine(outputPos);
        assertNotSame(left, back, "what loads is another object than what was unloaded");

        furnace.checkStructurePattern();

        assertTrue(furnace.isStructureFormed());
        assertEquals(40, furnace.getRecipeMapWorkable().getProgress(), "the recipe goes on from where it was");
        List<IItemHandlerModifiable> outputs = furnace.getAbilities(MultiblockAbility.EXPORT_ITEMS);
        assertEquals(1, outputs.size());
        assertSame(back, furnace.getAbilityOwner(MultiblockAbility.EXPORT_ITEMS, outputs.get(0)));
        assertSame(furnace, ((MetaTileEntityItemBus) back).getController());
        assertNull(((MetaTileEntityItemBus) left).getController(), "the object that was unloaded holds nothing");
    }

    @Test
    void aControllerWhoseCubeUnloadsLetsItsPartsGoAndIsSavedWithItsWork() {
        world.unload(furnace.getPos()::equals);

        for (BlockPos pos : new BlockPos[] {energyPos, inputPos, outputPos}) {
            assertFalse(
                    ((IMultiblockPart) world.machine(pos)).isAttachedToMultiBlock(),
                    "a part does not stay with a controller that left the world");
        }
        NBTTagCompound saved = furnace.getRecipeMapWorkable().serializeNBT();
        assertEquals(40, saved.getInteger("Progress"), "the controller is saved with the recipe it was running");
        assertEquals(100, saved.getInteger("MaxProgress"));
    }

    @Test
    void aPartDoesNotAnswerToAControllerThatLeftTheWorldAndKeptHoldOfIt() {
        MetaTileEntityItemBus output = (MetaTileEntityItemBus) world.machine(outputPos);
        controllerLetsNothingGo = true;
        world.unload(furnace.getPos()::equals);
        assertTrue(furnace.getMultiblockParts().contains(output), "the controller still lists the part");

        assertNull(output.getController());
        assertFalse(output.isAttachedToMultiBlock());
    }

    @Test
    void aCasingOutOfSightDoesNotStopAFormedStructure() {
        world.unload(casingPos::equals);
        for (int i = 0; i < 3; i++) furnace.checkStructurePattern();

        assertTrue(furnace.isStructureFormed(), "a block that was there is there still: nothing changes it unseen");
        assertEquals(0, world.unloadedReads);
        assertEquals(40, furnace.getRecipeMapWorkable().getProgress());
    }

    @Test
    void aBrokenStructureGivesUpItsWork() {
        world.put(casingPos, Blocks.AIR.getDefaultState());
        furnace.checkStructurePattern();

        assertFalse(furnace.isStructureFormed());
        assertEquals(0, furnace.getRecipeMapWorkable().getProgress(), "breaking the structure voids the recipe");
    }

    @Test
    void aHatchReplacedBetweenTwoChecksIsTakenInPlaceOfTheOneHeld() {
        MetaTileEntity held = world.machine(outputPos);
        MetaTileEntityItemBus other = new MetaTileEntityItemBus(GTUtility.gregtechId("unloading_output"), 1, true);
        world.put(outputPos, other);

        furnace.checkStructurePattern();

        assertTrue(furnace.isStructureFormed());
        List<IItemHandlerModifiable> outputs = furnace.getAbilities(MultiblockAbility.EXPORT_ITEMS);
        assertEquals(1, outputs.size());
        assertSame(other, furnace.getAbilityOwner(MultiblockAbility.EXPORT_ITEMS, outputs.get(0)));
        assertNull(((MetaTileEntityItemBus) held).getController());
        assertEquals(40, furnace.getRecipeMapWorkable().getProgress(), "taking another hatch does not void the recipe");
    }

    @Test
    void aControllerDoesNotLoadTheWorldToFindItsStructure() {
        world.unload(pos -> !pos.equals(furnace.getPos()));
        furnace.structurePattern.clearCache();
        for (int i = 0; i < 3; i++) furnace.checkStructurePattern();

        assertEquals(0, world.unloadedReads);
        assertFalse(furnace.isStructureFormed());
        assertTrue(furnace.structurePattern.metUnloaded(), "the check ended without an answer, not with a no");
    }

    private void work(int progress, int maxProgress) {
        NBTTagCompound running = furnace.getRecipeMapWorkable().serializeNBT();
        running.setBoolean("WorkEnabled", true);
        running.setBoolean("CanRecipeProgress", true);
        running.setInteger("Progress", progress);
        running.setInteger("MaxProgress", maxProgress);
        running.setLong("RecipeEUt", 120);
        furnace.getRecipeMapWorkable().deserializeNBT(running);
        assertEquals(progress, furnace.getRecipeMapWorkable().getProgress());
    }

    private static BlockPos position(int x, int y, int z) {
        return RelativeDirection.setActualRelativeOffset(
                x - 1, y, z - 2, EnumFacing.NORTH, EnumFacing.NORTH, false, new RelativeDirection[] {
                    RelativeDirection.RIGHT, RelativeDirection.UP, RelativeDirection.BACK
                });
    }

    /** A world whose parts can be unloaded and loaded again, and that counts every look into an unloaded part. */
    private static final class Scene extends DummyWorld {

        private final Map<BlockPos, TileEntity> tiles = new HashMap<>();
        private final Map<BlockPos, IBlockState> states = new HashMap<>();
        Predicate<BlockPos> unloadedWhere = pos -> false;
        int unloadedReads;

        void put(BlockPos pos, MetaTileEntity machine) {
            MetaTileEntityHolder holder = new MetaTileEntityHolder() {

                {
                    setRawMetaTileEntity(machine);
                }
            };
            holder.setWorld(this);
            holder.setPos(pos);
            tiles.put(pos, holder);
            // the pattern keeps a tile only beside a state that can hold one
            states.put(pos, Blocks.CHEST.getDefaultState());
        }

        void put(BlockPos pos, IBlockState state) {
            tiles.remove(pos);
            states.put(pos, state);
        }

        MetaTileEntity machine(BlockPos pos) {
            return ((MetaTileEntityHolder) tiles.get(pos)).getMetaTileEntity();
        }

        /** Unloads a part of the world the way the game does: its tiles are told first, and stay valid. */
        void unload(Predicate<BlockPos> part) {
            for (Map.Entry<BlockPos, TileEntity> tile : new ArrayList<>(tiles.entrySet())) {
                if (part.test(tile.getKey())) ((MetaTileEntityHolder) tile.getValue()).onOwnPartUnloading();
            }
            this.unloadedWhere = part;
        }

        /** Loads the unloaded part again: every machine in it is read from what it saved, into a new object. */
        void loadAnew() {
            Predicate<BlockPos> part = this.unloadedWhere;
            this.unloadedWhere = pos -> false;
            for (Map.Entry<BlockPos, TileEntity> tile : new ArrayList<>(tiles.entrySet())) {
                if (!part.test(tile.getKey())) continue;
                MetaTileEntity old = ((MetaTileEntityHolder) tile.getValue()).getMetaTileEntity();
                MetaTileEntity fresh = old.createMetaTileEntity(null);
                put(tile.getKey(), fresh);
                fresh.readFromNBT(old.writeToNBT(new NBTTagCompound()));
            }
        }

        @Override
        public TileEntity getTileEntity(BlockPos pos) {
            if (unloadedWhere.test(pos)) {
                unloadedReads++;
                return null;
            }
            return tiles.get(pos);
        }

        @Override
        public IBlockState getBlockState(BlockPos pos) {
            if (states == null) return Blocks.AIR.getDefaultState();
            if (unloadedWhere.test(pos)) {
                unloadedReads++;
                return Blocks.AIR.getDefaultState();
            }
            return states.getOrDefault(pos, Blocks.AIR.getDefaultState());
        }

        @Override
        public boolean isBlockLoaded(BlockPos pos) {
            return !unloadedWhere.test(pos);
        }

        @Override
        public void markChunkDirty(BlockPos pos, TileEntity tile) {}
    }
}
