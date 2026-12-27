package gregtech.client.renderer.look;

import dev.orthlib.api.mesh.PartLayer;
import dev.orthlib.api.render.GameLayer;
import gregtech.client.renderer.EmissiveLayer;
import java.util.List;
import net.minecraft.util.BlockRenderLayer;
import net.minecraftforge.client.MinecraftForgeClient;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/** One layer a slice's faces are asked for in, from the lowest to the topmost. */
@SideOnly(Side.CLIENT)
enum MultimeshPass {
    SOLID(PartLayer.game(GameLayer.SOLID)),
    CUTOUT_MIPPED(PartLayer.game(GameLayer.CUTOUT_MIPPED)),
    CUTOUT(PartLayer.game(GameLayer.CUTOUT)),
    TRANSLUCENT(PartLayer.game(GameLayer.TRANSLUCENT)),
    EMISSIVE(PartLayer.declared(LookSink.BLOOM));

    private static final List<MultimeshPass> ALL = List.of(values());

    private final PartLayer layer;
    private final List<MultimeshPass> alone = List.of(this);

    MultimeshPass(PartLayer layer) {
        this.layer = layer;
    }

    PartLayer layer() {
        return layer;
    }

    /** @return what this thread is meshing; every layer where no layer is named, as for the cracks of a broken block */
    static List<MultimeshPass> current() {
        if (EmissiveLayer.isMeshing()) return EMISSIVE.alone;
        BlockRenderLayer game = MinecraftForgeClient.getRenderLayer();
        if (game == null) return ALL;
        MultimeshPass pass = valueOf(game.name());
        return EmissiveLayer.isCurrent() ? List.of(pass, EMISSIVE) : pass.alone;
    }
}
