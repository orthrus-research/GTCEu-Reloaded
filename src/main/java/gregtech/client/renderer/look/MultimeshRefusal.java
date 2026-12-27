package gregtech.client.renderer.look;

import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * Why a multimesh file cannot be used: the rule of the format that it breaks, and the place in the file where it does.
 */
@SideOnly(Side.CLIENT)
final class MultimeshRefusal extends IllegalArgumentException {

    private final String rule;

    MultimeshRefusal(String rule, String where, String problem) {
        super(rule + " at " + where + ": " + problem);
        this.rule = rule;
    }

    /** @return the name of the rule, as the format names it */
    String rule() {
        return rule;
    }
}
