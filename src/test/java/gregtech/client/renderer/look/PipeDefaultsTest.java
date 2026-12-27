package gregtech.client.renderer.look;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gregtech.Bootstrap;
import gregtech.api.look.PipeLookKeys;
import gregtech.api.look.PipeLookState;
import gregtech.api.pipenet.block.BlockPipe;
import gregtech.common.pipelike.optical.BlockOpticalPipe;
import gregtech.common.pipelike.optical.OpticalPipeType;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.EnumBlockRenderType;
import net.minecraftforge.common.property.IExtendedBlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** What a pipe block that brings nothing of its own gets. */
class PipeDefaultsTest {

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
    }

    @Test
    void theColourHandlerAnswersTheLooksColours() {
        PipeLookState.Look look = new PipeLookState.Look();
        look.key(PipeLookKeys.optical(false))
                .colour(PipeLookState.COLOUR, 0x123456)
                .colour(PipeLookState.INSULATION, 0x654321);
        BlockOpticalPipe pipe = new BlockOpticalPipe(OpticalPipeType.NORMAL);
        IBlockState state = ((IExtendedBlockState) pipe.getDefaultState())
                .withProperty(BlockPipe.LOOK, look.build(0, 0, null, 0xFFFFFF, 0, false, this));
        assertEquals(0x123456, colour(state, PipeLookState.COLOUR));
        assertEquals(0x654321, colour(state, PipeLookState.INSULATION));
        assertEquals(0xFFFFFF, colour(state, -1));
        assertEquals(0xFFFFFF, colour(pipe.getDefaultState(), PipeLookState.COLOUR));
    }

    @Test
    void onlyAPipeThatOverridesTheRenderTypeBringsItsOwnModel() {
        assertFalse(PipeDefaults.overridesRenderType(BlockOpticalPipe.class));
        assertFalse(PipeDefaults.overridesRenderType(Plain.class));
        assertTrue(PipeDefaults.overridesRenderType(OwnRenderType.class));
        assertTrue(PipeDefaults.overridesRenderType(BelowOwnRenderType.class));
    }

    private static int colour(IBlockState state, int tint) {
        return PipeDefaults.LOOK_COLOURS.colorMultiplier(state, null, null, tint);
    }

    private static class Plain extends BlockOpticalPipe {

        Plain() {
            super(OpticalPipeType.NORMAL);
        }
    }

    private static class OwnRenderType extends Plain {

        @Override
        public EnumBlockRenderType getRenderType(IBlockState state) {
            return EnumBlockRenderType.MODEL;
        }
    }

    private static class BelowOwnRenderType extends OwnRenderType {}
}
