package gregtech.api.metatileentity.multiblock;

import java.util.function.Function;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/** On a client, the moving parts of one formed machine's model: what its tile asks of whoever draws them. */
@ApiStatus.Internal
@SideOnly(Side.CLIENT)
public interface MultimeshMovingParts {

    /** Sets what makes the moving parts of a controller, {@code null} for one that is not drawn as a machine. */
    static void provide(Function<MultiblockControllerBase, @Nullable MultimeshMovingParts> provider) {
        Provider.current = provider;
    }

    /** @return new moving parts for a controller with a model, or {@code null} where there are none to draw */
    static @Nullable MultimeshMovingParts of(MultiblockControllerBase controller) {
        return Provider.current.apply(controller);
    }

    /** One client tick of the controller. */
    void tick();

    /** @return whether something of the machine moves now; where nothing does, nothing else here is asked */
    boolean moves();

    /** @return whether a moving part is drawn in a render pass */
    boolean draws(int pass);

    /** @return what holds the controller's cube and the moving parts in every pose, or {@code null} while none move */
    @Nullable
    AxisAlignedBB box();

    /** @return whether a part leaves the controller's cube, so that it is drawn also with the controller off screen */
    boolean global();

    /** @return how far away the controller is still drawn, squared */
    double viewDistanceSquared();

    /**
     * Writes the moving parts into a block buffer, with the controller at a position in the buffer.
     *
     * @param pass   the render pass, or a negative number for all
     * @param direct whether the buffer is the one all tiles share, which is drawn from the same point of view later in
     *               the pass, so that parts may be drawn at once and left out of it
     */
    void render(BufferBuilder buffer, double x, double y, double z, float partialTicks, int pass, boolean direct);

    /** Holds the one provider a client has. */
    final class Provider {

        private static Function<MultiblockControllerBase, @Nullable MultimeshMovingParts> current = controller -> null;

        private Provider() {}
    }
}
