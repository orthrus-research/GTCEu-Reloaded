package gregtech.api.block;

import codechicken.lib.vec.Vector3;
import net.minecraft.client.particle.ParticleManager;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

public interface ICustomParticleBlock {

    @SideOnly(Side.CLIENT)
    void handleCustomParticle(
            World worldObj,
            BlockPos blockPos,
            ParticleManager particleManager,
            Vector3 entityPos,
            int numberOfParticles);
}
