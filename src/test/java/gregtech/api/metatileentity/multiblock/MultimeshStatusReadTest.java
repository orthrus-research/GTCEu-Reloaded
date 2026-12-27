package gregtech.api.metatileentity.multiblock;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.GameStateExtension;
import gregtech.api.capability.impl.AbstractRecipeLogic;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.interfaces.IGregTechTileEntity;
import gregtech.api.pattern.BlockPattern;
import gregtech.api.recipes.RecipeMaps;
import gregtech.api.util.GTUtility;
import gregtech.api.util.world.DummyWorld;
import gregtech.client.renderer.ICubeRenderer;
import java.lang.reflect.Field;
import net.minecraft.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** Asking a machine what it does is not a tick of it. */
@ExtendWith(GameStateExtension.class)
class MultimeshStatusReadTest {

    private static final class Machine extends RecipeMapMultiblockController {

        long tick = 1;

        Machine() {
            super(GTUtility.gregtechId("multimesh_status_read_test"), RecipeMaps.MACERATOR_RECIPES);
        }

        @Override
        public MetaTileEntity createMetaTileEntity(IGregTechTileEntity tileEntity) {
            return new Machine();
        }

        @Override
        protected BlockPattern createStructurePattern() {
            return null;
        }

        @Override
        public ICubeRenderer getBaseTexture(IMultiblockPart part) {
            return null;
        }

        @Override
        public World getWorld() {
            return DummyWorld.INSTANCE;
        }

        @Override
        public long getOffsetTimer() {
            return tick;
        }
    }

    private static void work(AbstractRecipeLogic logic, int progress) throws ReflectiveOperationException {
        for (String name : new String[] {"progressTime", "maxProgressTime"}) {
            Field field = AbstractRecipeLogic.class.getDeclaredField(name);
            field.setAccessible(true);
            field.setInt(logic, name.equals("progressTime") ? progress : 200);
        }
    }

    @Test
    void aReadBetweenTwoTicksLeavesARunningMachineRunning() throws ReflectiveOperationException {
        Machine machine = new Machine();
        work(machine.getRecipeLogic(), 5);
        assertEquals(MultimeshState.ACTIVE, machine.observeMultimesh().state());

        // the timer has moved on, the work of the next tick has not been done
        machine.tick = 2;
        assertEquals(MultimeshState.ACTIVE, machine.getMultimeshStatus().state());

        work(machine.getRecipeLogic(), 6);
        assertEquals(new MultimeshStatus(MultimeshState.ACTIVE, false, 6, 200), machine.observeMultimesh());

        machine.tick = 3;
        assertEquals(MultimeshState.PAUSED, machine.observeMultimesh().state(), "a tick without advance is held up");
    }
}
