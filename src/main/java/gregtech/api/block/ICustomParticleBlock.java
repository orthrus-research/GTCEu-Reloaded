package gregtech.api.block;

import net.minecraft.client.particle.ParticleManager;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

public interface ICustomParticleBlock {

    @SideOnly(Side.CLIENT)
    void handleCustomParticle(
            World worldObj, BlockPos blockPos, ParticleManager particleManager, Vec3d entityPos, int numberOfParticles);
}
