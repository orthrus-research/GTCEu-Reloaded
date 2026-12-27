package gregtech.client.renderer.look;

import gregtech.api.metatileentity.multiblock.MultiblockControllerBase;
import gregtech.client.utils.TrackedDummyWorld;
import java.util.Set;
import java.util.function.BiFunction;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Whether one structure of a recipe page is shown with its model or as its blocks. Only a view of the whole structure
 * can show the model: a slice of a model says nothing about the blocks.
 */
@SideOnly(Side.CLIENT)
public final class MultimeshPreviewView {

    private final BiFunction<MultiblockControllerBase, Set<BlockPos>, MultimeshPreview> reader;
    private boolean read;

    @Nullable
    private MultimeshPreview preview;

    private boolean blocks;

    public MultimeshPreviewView() {
        this(MultimeshPreview::of);
    }

    MultimeshPreviewView(BiFunction<MultiblockControllerBase, Set<BlockPos>, MultimeshPreview> reader) {
        this.reader = reader;
    }

    /**
     * Sets what the world draws from now on.
     *
     * @param whole whether the whole structure is in view, which the controller needs to be read the first time
     * @return whether there is a model to switch to and from in this view
     */
    public boolean show(
            @NotNull TrackedDummyWorld world, @Nullable MultiblockControllerBase controller, boolean whole) {
        if (whole && !read && controller != null) {
            read = true;
            preview = reader.apply(controller, world.renderedBlocks);
        }
        boolean shows = whole && preview != null && preview.shows();
        world.setMultimeshPreview(shows && !blocks ? preview : null);
        return shows;
    }

    /** @return whether the blocks were asked for instead of the model */
    public boolean blocks() {
        return blocks;
    }

    public void toggle() {
        blocks = !blocks;
    }

    /** Starts with the model again. */
    public void reset() {
        blocks = false;
    }

    /** @return a view for another structure, with the same choice */
    @NotNull
    public MultimeshPreviewView anew() {
        MultimeshPreviewView next = new MultimeshPreviewView(reader);
        next.blocks = blocks;
        return next;
    }
}
