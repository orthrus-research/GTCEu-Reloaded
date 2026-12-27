package gregtech.api.pattern;

import java.util.Collections;
import java.util.List;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.translation.I18n;

/** The structure needs a position that belongs to another structure. */
public class PatternTakenError extends PatternError {

    private final BlockPos taken;

    public PatternTakenError(BlockPos taken) {
        this.taken = taken;
    }

    @Override
    public BlockPos getPos() {
        return this.taken;
    }

    @Override
    public List<List<ItemStack>> getCandidates() {
        return Collections.emptyList();
    }

    // the translation both sides have: the server asks for this text too
    @SuppressWarnings("deprecation")
    @Override
    public String getErrorInfo() {
        return I18n.translateToLocalFormatted(
                "gregtech.multiblock.pattern.error.taken", this.taken.getX(), this.taken.getY(), this.taken.getZ());
    }
}
