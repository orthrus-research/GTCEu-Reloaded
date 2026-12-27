package gregtech.client.renderer.look;

import gregtech.api.look.PipeLookState;
import gregtech.api.pipenet.block.BlockPipe;
import gregtech.api.util.GTLog;
import gregtech.client.model.SimpleStateMapper;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.renderer.BlockModelShapes;
import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import net.minecraft.client.renderer.block.statemap.BlockStateMapper;
import net.minecraft.client.renderer.block.statemap.DefaultStateMapper;
import net.minecraft.client.renderer.block.statemap.IStateMapper;
import net.minecraft.client.renderer.color.BlockColors;
import net.minecraft.client.renderer.color.IBlockColor;
import net.minecraft.util.EnumBlockRenderType;
import net.minecraftforge.client.model.ModelLoader;
import net.minecraftforge.common.property.IExtendedBlockState;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * What every registered pipe block gets unless it brings its own: the pipe model ({@link PipeModel}) for its states and
 * the colours of its look for the model's tints. Both are given from the model and colour registry events at the highest
 * priority, so that what an addon registers in them, or has registered before them, stands.
 * <p>
 * A pipe block brings its own model when a state mapper already set maps it elsewhere than the game would by
 * itself, or when its class overrides {@code getRenderType} below {@link BlockPipe}: one drawn from its own blockstate
 * file had to.
 */
@SideOnly(Side.CLIENT)
public final class PipeDefaults {

    private static final Set<Block> UNREADABLE = new HashSet<>();

    /** The colour of each tint of a pipe's look, white for what has none. */
    static final IBlockColor LOOK_COLOURS = (state, world, pos, tintIndex) -> {
        if (tintIndex >= 0 && tintIndex < PipeLookState.TINTS && state instanceof IExtendedBlockState extended) {
            PipeLookState look = extended.getValue(BlockPipe.LOOK);
            if (look != null) return look.colours()[tintIndex];
        }
        return 0xFFFFFF;
    };

    private PipeDefaults() {}

    /** Maps the states of the pipe blocks that bring no model to the pipe model. */
    public static void mapStates() {
        BlockStateMapper set = mappersSoFar();
        IStateMapper pipeModel = new SimpleStateMapper(PipeModel.LOCATION);
        for (Block block : Block.REGISTRY) {
            if (!(block instanceof BlockPipe) || overridesRenderType(block.getClass())) continue;
            Map<IBlockState, ModelResourceLocation> states = states(set, block);
            if (states != null && states.equals(new DefaultStateMapper().putStateModelLocations(block))) {
                ModelLoader.setCustomStateMapper(block, pipeModel);
            }
        }
    }

    /** Tints the pipe blocks drawn by the pipe model with the colours of their looks. */
    public static void registerColours(BlockColors colours) {
        BlockStateMapper set = mappersSoFar();
        for (Block block : Block.REGISTRY) {
            if (!(block instanceof BlockPipe) || overridesRenderType(block.getClass())) continue;
            Map<IBlockState, ModelResourceLocation> states = states(set, block);
            if (states != null && !states.isEmpty() && states.values().stream().allMatch(PipeModel.LOCATION::equals)) {
                colours.registerBlockColorHandler(LOOK_COLOURS, block);
            }
        }
    }

    /**
     * The state mappers set up to now, as the game will read them: a {@link BlockModelShapes} takes all of Forge's
     * mappers into a map of its own when it is made, and making one changes nothing outside it.
     */
    private static BlockStateMapper mappersSoFar() {
        return new BlockModelShapes(null).getBlockStateMapper();
    }

    /** @return the model of each state of a block, or {@code null} where its mapper throws */
    private static Map<IBlockState, ModelResourceLocation> states(BlockStateMapper set, Block block) {
        try {
            return set.getVariants(block);
        } catch (RuntimeException | LinkageError e) {
            if (UNREADABLE.add(block)) {
                GTLog.logger.error(
                        "Could not read the state mapper of {}; it is left as set", block.getRegistryName(), e);
            }
            return null;
        }
    }

    /**
     * Whether a class below {@link BlockPipe} overrides {@code getRenderType}, told by its signature, since the name is
     * not the same in a development environment and in the game.
     */
    static boolean overridesRenderType(Class<?> pipe) {
        try {
            for (Class<?> at = pipe; at != BlockPipe.class; at = at.getSuperclass()) {
                for (Method method : at.getDeclaredMethods()) {
                    if (!method.isSynthetic()
                            && !Modifier.isStatic(method.getModifiers())
                            && Modifier.isPublic(method.getModifiers())
                            && method.getReturnType() == EnumBlockRenderType.class
                            && method.getParameterCount() == 1
                            && method.getParameterTypes()[0] == IBlockState.class) {
                        return true;
                    }
                }
            }
        } catch (LinkageError | TypeNotPresentException e) {
            // an addon's signature may name a class that is not there; its mapper still says whether it has a model
        }
        return false;
    }
}
