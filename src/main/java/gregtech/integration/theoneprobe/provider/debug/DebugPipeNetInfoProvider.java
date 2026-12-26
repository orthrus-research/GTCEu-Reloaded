package gregtech.integration.theoneprobe.provider.debug;

import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.interfaces.IGregTechTileEntity;
import gregtech.api.pipenet.engine.PipeGraph;
import gregtech.api.pipenet.engine.PipeNode;
import gregtech.api.pipenet.tile.TileEntityPipeBase;
import gregtech.common.ConfigHolder;
import java.util.ArrayList;
import java.util.List;
import mcjty.theoneprobe.api.IProbeHitData;
import mcjty.theoneprobe.api.IProbeInfo;
import mcjty.theoneprobe.api.IProbeInfoProvider;
import mcjty.theoneprobe.api.ProbeMode;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import org.jetbrains.annotations.NotNull;

public class DebugPipeNetInfoProvider implements IProbeInfoProvider {

    @Override
    public String getID() {
        return "gregtech:debug_pipe_net_provider";
    }

    @Override
    public void addProbeInfo(
            @NotNull ProbeMode mode,
            @NotNull IProbeInfo probeInfo,
            @NotNull EntityPlayer player,
            @NotNull World world,
            @NotNull IBlockState blockState,
            @NotNull IProbeHitData data) {
        if (ConfigHolder.misc.debug) {
            TileEntity tileEntity = world.getTileEntity(data.getPos());
            if (tileEntity instanceof IGregTechTileEntity) {
                MetaTileEntity metaTileEntity = ((IGregTechTileEntity) tileEntity).getMetaTileEntity();
                if (metaTileEntity != null) {
                    List<String> list = new ArrayList<>();
                    list.add("MetaTileEntity Id: " + metaTileEntity.metaTileEntityId);
                    metaTileEntity.addDebugInfo(list);
                    list.forEach(probeInfo::text);
                }
            }
            if (tileEntity instanceof TileEntityPipeBase<?, ?> pipeTile) {
                PipeGraph graph = pipeTile.pipeGraph();
                PipeNode node = graph == null
                        ? null
                        : graph.at(
                                data.getPos().getX(),
                                data.getPos().getY(),
                                data.getPos().getZ());
                if (node != null) {
                    probeInfo.text("Joined pipes: " + graph.groupSize(node));
                    probeInfo.text("Node Info: ");
                    probeInfo.text("{open: " + node.open() + ", blocked: " + node.blocked() + ", ends: "
                            + node.endpoints() + ", in a run: " + (node.run() != null) + "}");
                }
                probeInfo.text("tile open: " + pipeTile.getConnections());
            }
        }
    }
}
