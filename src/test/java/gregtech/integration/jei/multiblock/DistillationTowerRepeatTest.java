package gregtech.integration.jei.multiblock;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntityHolder;
import gregtech.api.metatileentity.multiblock.MultiblockControllerBase;
import gregtech.api.util.world.DummyWorld;
import gregtech.common.blocks.BlockMetalCasing;
import gregtech.common.blocks.MetaBlocks;
import gregtech.common.metatileentities.multi.multiblockpart.*;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The maintenance hatch in the top layer of a distillation tower, which the pattern tries as one more middle layer
 * first. The controller stands at the origin facing north, so the tower is at x -1 to 1 and z 0 to 2.
 */
class DistillationTowerRepeatTest {

    private static final int[][] SIDES = {{0, 0}, {0, 2}, {-1, 1}, {1, 1}};

    private static PreviewTestRegistry registry;

    @BeforeAll
    static void setup() throws ReflectiveOperationException {
        registry = new PreviewTestRegistry();
    }

    @AfterAll
    static void restore() throws IllegalAccessException {
        if (registry != null) registry.close();
    }

    @Test
    void theTopLayerTakesTheMaintenanceHatchAtEverySideAndHeight() {
        for (int height = 1; height <= 11; height++) {
            for (int[] side : SIDES) {
                Tower tower = new Tower(height);
                BlockPos pos = new BlockPos(side[0], height + 1, side[1]);
                tower.put(pos, maintenance());
                assertTrue(tower.matches(), "maintenance hatch at " + pos);
                assertEquals(height, tower.controller.structurePattern.formedRepetitionCount[1]);
            }
        }
    }

    @Test
    void aSecondMaintenanceHatchIsRefused() {
        for (int height : new int[] {1, 5, 10, 11}) {
            for (int[] side : SIDES) {
                Tower tower = new Tower(height);
                tower.put(new BlockPos(0, 1, 2), maintenance());
                tower.put(new BlockPos(side[0], height + 1, side[1]), maintenance());
                assertFalse(tower.matches(), "height " + height);
            }
        }
    }

    private static MetaTileEntity maintenance() {
        return new MetaTileEntityMaintenanceHatch(PreviewTestRegistry.id("maintenance_part"), false);
    }

    /** A tower of casings with its energy hatch and fluid input, and no maintenance hatch. */
    private static final class Tower extends DummyWorld {

        private final Map<BlockPos, TileEntity> tiles = new HashMap<>();
        private final Map<BlockPos, IBlockState> states = new HashMap<>();
        final MultiblockControllerBase controller;

        Tower(int height) {
            for (int y = 0; y <= height + 1; y++) {
                for (int x = -1; x <= 1; x++) {
                    for (int z = 0; z <= 2; z++) {
                        boolean core = x == 0 && z == 1 && y > 0 && y <= height;
                        if (!core) {
                            states.put(
                                    new BlockPos(x, y, z),
                                    MetaBlocks.METAL_CASING.getState(BlockMetalCasing.MetalCasingType.STAINLESS_CLEAN));
                        }
                    }
                }
            }
            controller = (MultiblockControllerBase) registry.tower.createMetaTileEntity(null);
            controller.setFrontFacing(EnumFacing.NORTH);
            put(BlockPos.ORIGIN, controller);
            controller.reinitializeStructurePattern();
            put(
                    new BlockPos(-1, 0, 0),
                    new MetaTileEntityEnergyHatch(PreviewTestRegistry.id("energy_part"), 1, 2, false));
            put(new BlockPos(1, 0, 0), new MetaTileEntityFluidHatch(PreviewTestRegistry.id("input_part"), 1, false));
        }

        void put(BlockPos pos, MetaTileEntity machine) {
            MetaTileEntityHolder holder = new MetaTileEntityHolder() {

                {
                    setRawMetaTileEntity(machine);
                }
            };
            holder.setWorld(this);
            holder.setPos(pos);
            tiles.put(pos, holder);
            // tile-capable, as the pattern's snapshot of a hatch needs
            states.put(pos, Blocks.CHEST.getDefaultState());
        }

        boolean matches() {
            return controller.structurePattern.checkPatternFastAt(
                            this, BlockPos.ORIGIN, EnumFacing.SOUTH, EnumFacing.NORTH, false)
                    != null;
        }

        @Override
        public TileEntity getTileEntity(BlockPos pos) {
            return tiles.get(pos);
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
