package gregtech.api.pipenet.tile;

import gregtech.api.configuration.ConfigurationAdapter;
import gregtech.api.metatileentity.interfaces.INeighborCache;
import gregtech.api.pipenet.block.BlockPipe;
import gregtech.api.pipenet.block.IPipeType;
import gregtech.api.unification.material.Material;
import java.util.function.Consumer;
import net.minecraft.network.PacketBuffer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.common.capabilities.Capability;
import org.jetbrains.annotations.Nullable;

public interface IPipeTile<PipeType extends Enum<PipeType> & IPipeType<NodeDataType>, NodeDataType>
        extends INeighborCache {

    World getPipeWorld();

    default @Nullable ConfigurationAdapter getConfigurationAdapter() {
        return null;
    }

    BlockPos getPipePos();

    @Override
    default World world() {
        return getPipeWorld();
    }

    @Override
    default BlockPos pos() {
        return getPipePos();
    }

    default long getTickTimer() {
        return getPipeWorld().getTotalWorldTime();
    }

    BlockPipe<PipeType, NodeDataType> getPipeBlock();

    void transferDataFrom(IPipeTile<PipeType, NodeDataType> sourceTile);

    int getPaintingColor();

    void setPaintingColor(int paintingColor);

    boolean isPainted();

    int getDefaultPaintingColor();

    int getConnections();

    int getNumConnections();

    boolean isConnected(EnumFacing side);

    void setConnection(EnumFacing side, boolean connected, boolean fromNeighbor);

    /**
     * What pipes of this family hand to pipes of another family that stand beside them, or null if they open their
     * faces to pipes of their own family alone. Two pipes of different families can open the faces between them
     * only if both name the same capability here; each is then to the other what a machine with that capability
     * is, and neither needs to know the other's classes.
     */
    default @Nullable Capability<?> getCarriedCapability() {
        return null;
    }

    /**
     * Whether this pipe would open {@code side} to the pipe of another family that stands there. Both pipes are
     * asked, and the faces open only if both would. A family that is choosier than
     * {@link #getCarriedCapability()} overrides this.
     */
    default boolean joinsOtherFamily(EnumFacing side, IPipeTile<?, ?> other) {
        Capability<?> carried = getCarriedCapability();
        return carried != null && carried == other.getCarriedCapability();
    }

    /** Whether two pipes are of one family, which is to say that their pipe types are of one enum. */
    static boolean sameFamily(IPipeTile<?, ?> one, IPipeTile<?, ?> other) {
        return one.getPipeType().getDeclaringClass() == other.getPipeType().getDeclaringClass();
    }

    /**
     * Whether two pipes of different families that stand side by side each take the other;
     * {@code side} is the face of {@code one} that looks at {@code other}.
     */
    static boolean joinAcrossFamilies(IPipeTile<?, ?> one, EnumFacing side, IPipeTile<?, ?> other) {
        return one.joinsOtherFamily(side, other) && other.joinsOtherFamily(side.getOpposite(), one);
    }

    // if a face is blocked it will still render as connected, but it won't be able to receive stuff from that direction
    default boolean canHaveBlockedFaces() {
        return true;
    }

    int getBlockedConnections();

    boolean isFaceBlocked(EnumFacing side);

    void setFaceBlocked(EnumFacing side, boolean blocked);

    int getVisualConnections();

    PipeType getPipeType();

    NodeDataType getNodeData();

    PipeCoverableImplementation getCoverableImplementation();

    @Nullable
    Material getFrameMaterial();

    boolean supportsTicking();

    IPipeTile<PipeType, NodeDataType> setSupportsTicking();

    boolean canPlaceCoverOnSide(EnumFacing side);

    <T> T getCapability(Capability<T> capability, EnumFacing side);

    <T> T getCapabilityInternal(Capability<T> capability, EnumFacing side);

    void notifyBlockUpdate();

    /** Told after a cover has been fitted to this pipe or taken off it. */
    default void onCoversChanged() {}

    void writeCoverCustomData(int id, Consumer<PacketBuffer> writer);

    void markAsDirty();

    boolean isValidTile();

    void scheduleChunkForRenderUpdate();
}
