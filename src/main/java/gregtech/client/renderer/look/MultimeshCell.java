package gregtech.client.renderer.look;

import dev.orthlib.api.mesh.PartLayer;
import gregtech.api.block.MultimeshSlice;
import java.util.List;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.Nullable;

/** One cell of a held machine: which parts of which model it draws. It names the parts and holds no quads. */
@SideOnly(Side.CLIENT)
final class MultimeshCell implements MultimeshSlice {

    final ResourceLocation model;
    /** The model's quads as they were when the cell was made; the parts are its. */
    final MultimeshCatalog catalog;
    /** The cell in the model's own coordinates, at the count of the machine. */
    final BlockPos cell;

    final MultimeshTurn turn;
    final MultimeshPiece.CellKind kind;
    final List<MultimeshCatalog.Part> parts;

    /** The sides that are the casing's own, and the sides that are fully covered: a bit for each, by its index. */
    private final int handed;

    private final int covered;

    /** The game layers the cell's own faces are in, a bit each, and whether it has faces in a declared layer. */
    private final int layers;

    private final boolean glows;

    /** Whether the state asked about last can draw the cell. */
    @Nullable
    private volatile Fit fit;

    MultimeshCell(
            ResourceLocation model,
            MultimeshCatalog catalog,
            BlockPos cell,
            MultimeshTurn turn,
            MultimeshPiece.CellKind kind,
            List<MultimeshCatalog.Part> parts,
            int handed,
            int covered) {
        this.model = model;
        this.catalog = catalog;
        this.cell = cell;
        this.turn = turn;
        this.kind = kind;
        this.parts = parts;
        this.handed = handed;
        this.covered = covered;
        int game = 0;
        boolean declared = false;
        for (MultimeshCatalog.Part part : parts) {
            // a casing part is drawn in the layers of the block's own cube
            if (part.casing()) continue;
            switch (part.layer()) {
                case PartLayer.Game in ->
                    game |= 1 << BlockRenderLayer.valueOf(in.layer().name()).ordinal();
                case PartLayer.Declared in -> declared = true;
            }
        }
        this.layers = game;
        this.glows = declared;
    }

    /** @return whether faces of the cell's own are drawn in the game layer */
    boolean drawsIn(BlockRenderLayer layer) {
        return (layers >> layer.ordinal() & 1) != 0;
    }

    /** @return whether faces of the cell's own are drawn in a declared layer */
    boolean glows() {
        return glows;
    }

    /** @return whether the casing draws this side itself */
    boolean hands(EnumFacing side) {
        return (handed >> side.getIndex() & 1) != 0;
    }

    @Override
    public boolean covers(EnumFacing side) {
        return (covered >> side.getIndex() & 1) != 0;
    }

    /** @return whether both draw the same: a section meshed with one is right for the other */
    boolean draws(MultimeshCell other) {
        return catalog == other.catalog
                && kind == other.kind
                && turn.equals(other.turn)
                && handed == other.handed
                && covered == other.covered
                && parts.equals(other.parts);
    }

    /** @return what was found for this state, or {@code null} if another was asked about last */
    @Nullable
    Boolean fits(IBlockState state) {
        Fit known = fit;
        return known != null && known.state == state ? known.fits : null;
    }

    void keep(IBlockState state, boolean fits) {
        this.fit = new Fit(state, fits);
    }

    @Override
    public String toString() {
        return model + " " + cell;
    }

    private record Fit(IBlockState state, boolean fits) {}
}
