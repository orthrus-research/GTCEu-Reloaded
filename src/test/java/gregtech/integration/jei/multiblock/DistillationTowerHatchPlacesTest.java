package gregtech.integration.jei.multiblock;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.authlib.GameProfile;
import gregtech.api.block.machines.BlockMachine;
import gregtech.api.capability.impl.DistillationTowerLogicHandler;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntityHolder;
import gregtech.api.metatileentity.interfaces.IGregTechTileEntity;
import gregtech.api.metatileentity.multiblock.MultimeshUse;
import gregtech.api.pattern.BlockPattern;
import gregtech.api.pattern.MultiblockShapeInfo;
import gregtech.api.util.world.DummyWorld;
import gregtech.client.utils.TrackedDummyWorld;
import gregtech.common.blocks.BlockMetalCasing;
import gregtech.common.blocks.MetaBlocks;
import gregtech.common.metatileentities.multi.electric.MetaTileEntityDistillationTower;
import gregtech.common.metatileentities.multi.multiblockpart.*;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Where the distillation tower takes hatches. The controller stands at the origin facing north, so the tower is at
 * x -1 to 1 and z 0 to 2, with layer 0 as its base.
 */
class DistillationTowerHatchPlacesTest {

    private static final int[] HEIGHTS = {1, 5, 11};
    private static final int[][] SIDES = {{0, 0}, {0, 2}, {-1, 1}, {1, 1}};
    private static final int[][] CORNERS = {{-1, 0}, {1, 0}, {-1, 2}, {1, 2}};

    private static PreviewTestRegistry registry;
    private static MetaTileEntityDistillationTower advanced;

    @BeforeAll
    static void setup() throws ReflectiveOperationException {
        registry = new PreviewTestRegistry();
        advanced =
                registry.register(new MetaTileEntityDistillationTower(PreviewTestRegistry.id("advanced_tower"), true));
    }

    @AfterAll
    static void restore() throws IllegalAccessException {
        if (registry != null) registry.close();
    }

    @Test
    void upperCornersAndTheMiddleOfTheRoofTakeCasingsOnly() {
        for (int height : HEIGHTS) {
            Tower tower = new Tower(height);
            assertTrue(tower.matches(), "height " + height);
            for (Supplier<MetaTileEntity> hatch : List.<Supplier<MetaTileEntity>>of(
                    DistillationTowerHatchPlacesTest::fluidOutput, DistillationTowerHatchPlacesTest::maintenance)) {
                List<BlockPos> refused = new ArrayList<>();
                for (int y = 1; y <= height + 1; y++) {
                    for (int[] corner : CORNERS) refused.add(new BlockPos(corner[0], y, corner[1]));
                }
                refused.add(new BlockPos(0, height + 1, 1));
                for (BlockPos pos : refused) {
                    Tower changed = new Tower(height);
                    // one maintenance hatch at most: move it rather than add one
                    changed.casing(changed.maintenancePos);
                    MetaTileEntity part = hatch.get();
                    if (!(part instanceof MetaTileEntityMaintenanceHatch))
                        changed.world.put(changed.maintenancePos, maintenance());
                    changed.world.put(pos, part);
                    assertFalse(changed.matches(), part.getClass().getSimpleName() + " at " + pos);
                }
            }
        }
    }

    @Test
    void withoutModelsUpperCornersAndTheMiddleOfTheRoofTakeHatches() {
        MultimeshUse.setOnClient(false);
        try {
            for (int height : HEIGHTS) {
                for (int y = 1; y <= height + 1; y++) {
                    for (int[] corner : CORNERS) assertTakesHatches(height, new BlockPos(corner[0], y, corner[1]));

                    Tower two = new Tower(height);
                    two.world.put(new BlockPos(-1, y, 0), fluidOutput());
                    two.world.put(new BlockPos(1, y, 1), fluidOutput());
                    assertFalse(two.matches(), "a corner and a side output at layer " + y);
                }
                assertTakesHatches(height, new BlockPos(0, height + 1, 1));
            }
        } finally {
            MultimeshUse.setOnClient(true);
        }
    }

    private static void assertTakesHatches(int height, BlockPos pos) {
        Tower output = new Tower(height);
        output.world.put(pos, fluidOutput());
        assertTrue(output.matches(), "fluid output at " + pos);

        Tower maintained = new Tower(height);
        maintained.casing(maintained.maintenancePos);
        maintained.world.put(pos, maintenance());
        assertTrue(maintained.matches(), "maintenance at " + pos);
    }

    @Test
    void theMiddleOfEachSideOfEveryUpperLayerTakesAHatch() {
        for (int height : HEIGHTS) {
            for (int[] side : SIDES) {
                for (int y = 1; y <= height + 1; y++) {
                    BlockPos pos = new BlockPos(side[0], y, side[1]);
                    Tower output = new Tower(height);
                    if (pos.equals(output.maintenancePos)) output.world.put(new BlockPos(0, 1, 2), maintenance());
                    output.world.put(pos, fluidOutput());
                    assertTrue(output.matches(), "fluid output at " + pos);

                    Tower maintained = new Tower(height);
                    maintained.casing(maintained.maintenancePos);
                    maintained.world.put(pos, maintenance());
                    assertTrue(maintained.matches(), "maintenance at " + pos);
                }
            }
        }
    }

    @Test
    void aLayerTakesOneFluidOutputAndTheOutputsAreOrderedFromTheBottom() throws ReflectiveOperationException {
        for (int height : HEIGHTS) {
            Tower tower = new Tower(height);
            for (int y = 1; y <= height + 1; y++) {
                // the maintenance hatch has the front of layer 1; leave the second layer without an output
                if (y == 2) continue;
                int[] side = SIDES[1 + y % 3];
                MetaTileEntityFluidHatch hatch = fluidOutput();
                hatch.getExportFluids().fill(new FluidStack(FluidRegistry.WATER, y), true);
                tower.world.put(new BlockPos(side[0], y, side[1]), hatch);
            }
            tower.controller.checkStructurePattern();
            assertTrue(tower.controller.isStructureFormed());

            Field field = MetaTileEntityDistillationTower.class.getDeclaredField("handler");
            field.setAccessible(true);
            List<IFluidHandler> outputs =
                    ((DistillationTowerLogicHandler) field.get(tower.controller)).getOrderedFluidOutputs();
            assertEquals(height + 1, outputs.size());
            for (int i = 0; i < outputs.size(); i++) {
                FluidStack held = outputs.get(i).getTankProperties().length == 0
                        ? null
                        : outputs.get(i).getTankProperties()[0].getContents();
                assertEquals(i == 1 ? 0 : i + 1, held == null ? 0 : held.amount, "layer " + (i + 1));
            }

            for (int y = 1; y <= height + 1; y++) {
                Tower two = new Tower(height);
                two.world.put(new BlockPos(-1, y, 1), fluidOutput());
                two.world.put(new BlockPos(1, y, 1), fluidOutput());
                assertFalse(two.matches(), "two outputs at layer " + y);
            }
        }
    }

    @Test
    void theBaseTakesWhatItTookBefore() {
        for (int x = -1; x <= 1; x++) {
            for (int z = 0; z <= 2; z++) {
                if (x == 0 && z == 0) continue;
                BlockPos pos = new BlockPos(x, 0, z);
                for (MetaTileEntity part : new MetaTileEntity[] {energy(), itemOutput()}) {
                    Tower tower = new Tower(1);
                    tower.freeBase(pos);
                    tower.world.put(pos, part);
                    assertTrue(tower.matches(), part.getClass().getSimpleName() + " at " + pos);
                }
                Tower input = new Tower(1);
                input.casing(input.inputPos);
                if (pos.equals(input.energyPos)) input.freeBase(pos);
                input.world.put(pos, fluidInput());
                assertTrue(input.matches(), "fluid input at " + pos);
                for (MetaTileEntity part : new MetaTileEntity[] {fluidOutput(), maintenance()}) {
                    Tower tower = new Tower(1);
                    tower.freeBase(pos);
                    tower.world.put(pos, part);
                    assertFalse(tower.matches(), part.getClass().getSimpleName() + " at " + pos);
                }
            }
        }
    }

    @Test
    void everyPreviewExampleFormsWithoutAHatchInACornerOrTheRoof() {
        List<MultiblockShapeInfo> examples = registry.tower.getMatchingShapes();
        assertEquals(11, examples.size());
        try (MultiblockPreviewEditor editor = new MultiblockPreviewEditor(examples, TrackedDummyWorld::new)) {
            for (int i = 0; i < examples.size(); i++) {
                editor.selectExample(i);
                PreviewWorld scene = editor.activate();
                assertTrue(scene.valid, "example " + i + ": " + scene.error);
            }
        }
    }

    @Test
    void automaticBuildingGivesATowerThatForms() {
        Tower tower = new Tower(0);
        EntityPlayer player = new EntityPlayer(tower.world, new GameProfile(UUID.randomUUID(), "tower_test")) {

            @Override
            public boolean isSpectator() {
                return false;
            }

            @Override
            public boolean isCreative() {
                return true;
            }
        };
        tower.pattern().autoBuild(player, tower.controller);
        assertTrue(tower.matches());
    }

    private static MetaTileEntityFluidHatch fluidOutput() {
        return new MetaTileEntityFluidHatch(PreviewTestRegistry.id("output"), 1, true);
    }

    private static MetaTileEntityFluidHatch fluidInput() {
        return new MetaTileEntityFluidHatch(PreviewTestRegistry.id("input"), 1, false);
    }

    private static MetaTileEntityItemBus itemOutput() {
        return new MetaTileEntityItemBus(PreviewTestRegistry.id("items"), 1, true);
    }

    private static MetaTileEntityEnergyHatch energy() {
        return new MetaTileEntityEnergyHatch(PreviewTestRegistry.id("energy"), 1, 2, false);
    }

    private static MetaTileEntityMaintenanceHatch maintenance() {
        return new MetaTileEntityMaintenanceHatch(PreviewTestRegistry.id("maintenance_part"), false);
    }

    /** A tower of casings with its least hatches, or the controller alone where there are no middle layers. */
    static final class Tower {

        final TowerWorld world = new TowerWorld();
        final MetaTileEntityDistillationTower controller;
        final BlockPos energyPos = new BlockPos(-1, 0, 0);
        final BlockPos inputPos = new BlockPos(1, 0, 0);
        final BlockPos maintenancePos = new BlockPos(0, 1, 0);

        Tower(int height) {
            this(advanced, height);
        }

        Tower(MetaTileEntityDistillationTower prototype, int height) {
            controller = (MetaTileEntityDistillationTower) prototype.createMetaTileEntity(null);
            controller.setFrontFacing(EnumFacing.NORTH);
            world.put(BlockPos.ORIGIN, controller);
            controller.reinitializeStructurePattern();
            if (height == 0) return;
            for (int y = 0; y <= height + 1; y++) {
                for (int x = -1; x <= 1; x++) {
                    for (int z = 0; z <= 2; z++) {
                        boolean core = x == 0 && z == 1 && y > 0 && y <= height;
                        if (!core && !(x == 0 && y == 0 && z == 0)) casing(new BlockPos(x, y, z));
                    }
                }
            }
            world.put(energyPos, energy());
            world.put(inputPos, fluidInput());
            world.put(maintenancePos, maintenance());
        }

        void casing(BlockPos pos) {
            world.put(pos, MetaBlocks.METAL_CASING.getState(BlockMetalCasing.MetalCasingType.STAINLESS_CLEAN));
        }

        /** Moves the required base hatch at this position out of the way of what a test puts there. */
        void freeBase(BlockPos pos) {
            BlockPos spare = new BlockPos(pos.getX() == 0 ? -1 : 0, 0, 2);
            if (pos.equals(energyPos)) {
                casing(pos);
                world.put(spare, energy());
            } else if (pos.equals(inputPos)) {
                casing(pos);
                world.put(spare, fluidInput());
            }
        }

        BlockPattern pattern() {
            return controller.structurePattern;
        }

        boolean matches() {
            pattern().clearCache();
            return pattern().checkPatternFastAt(world, BlockPos.ORIGIN, EnumFacing.SOUTH, EnumFacing.NORTH, false)
                    != null;
        }
    }

    /** A world of blocks and tiles that makes the tile of a machine block placed in it. */
    static final class TowerWorld extends DummyWorld {

        private final Map<BlockPos, TileEntity> tiles = new HashMap<>();
        private final Map<BlockPos, IBlockState> states = new HashMap<>();

        void put(BlockPos pos, MetaTileEntity machine) {
            // tile-capable, as the pattern's snapshot of a hatch needs
            states.put(pos, Blocks.CHEST.getDefaultState());
            setTileEntity(pos, new MetaTileEntityHolder() {

                {
                    setRawMetaTileEntity(machine);
                }
            });
        }

        void put(BlockPos pos, IBlockState state) {
            tiles.remove(pos);
            states.put(pos, state);
        }

        @Override
        public boolean setBlockState(BlockPos pos, IBlockState state, int flags) {
            put(pos.toImmutable(), state);
            if (state.getBlock() instanceof BlockMachine) setTileEntity(pos, new MetaTileEntityHolder());
            return true;
        }

        @Override
        public void setTileEntity(BlockPos pos, TileEntity tile) {
            tile.setWorld(this);
            tile.setPos(pos.toImmutable());
            tiles.put(pos.toImmutable(), tile);
        }

        @Override
        public TileEntity getTileEntity(BlockPos pos) {
            TileEntity tile = tiles.get(pos);
            return tile instanceof IGregTechTileEntity ? tile : null;
        }

        @Override
        public IBlockState getBlockState(BlockPos pos) {
            return states == null
                    ? Blocks.AIR.getDefaultState()
                    : states.getOrDefault(pos, Blocks.AIR.getDefaultState());
        }

        @Override
        public boolean isBlockLoaded(BlockPos pos) {
            return true;
        }

        @Override
        public void markChunkDirty(BlockPos pos, TileEntity tile) {}
    }
}
