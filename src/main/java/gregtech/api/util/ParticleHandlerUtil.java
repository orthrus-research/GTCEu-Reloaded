package gregtech.api.util;

import gregtech.api.GTValues;
import gregtech.api.block.hit.BlockHit;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.ParticleDigging;
import net.minecraft.client.particle.ParticleManager;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.entity.Entity;
import net.minecraft.init.Blocks;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.RayTraceResult.Type;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

@SideOnly(Side.CLIENT)
public class ParticleHandlerUtil {

    public static void addBlockRunningEffects(
            World worldObj, Entity entity, TextureAtlasSprite atlasSprite, int spriteColor) {
        if (atlasSprite == null) return;
        double posX = entity.posX + (GTValues.RNG.nextFloat() - 0.5) * entity.width;
        double posY = entity.getEntityBoundingBox().minY + 0.1;
        double posZ = entity.posZ + (GTValues.RNG.nextFloat() - 0.5) * entity.width;
        ParticleManager manager = Minecraft.getMinecraft().effectRenderer;

        manager.addEffect(new DigParticle(
                worldObj,
                posX,
                posY,
                posZ,
                -entity.motionX * 4.0,
                1.5,
                -entity.motionZ * 4.0,
                atlasSprite,
                spriteColor));
    }

    public static void addBlockLandingEffects(
            World worldObj,
            Vec3d entityPos,
            TextureAtlasSprite atlasSprite,
            int spriteColor,
            ParticleManager manager,
            int numParticles) {
        if (atlasSprite == null) return;
        Vec3d end = entityPos.add(0, -4, 0);
        RayTraceResult traceResult = worldObj.rayTraceBlocks(entityPos, end, true, false, true);
        double speed = 0.15;

        if (traceResult != null && traceResult.typeOfHit == Type.BLOCK && numParticles != 0) {
            for (int i = 0; i < numParticles; i++) {
                double mX = GTValues.RNG.nextGaussian() * speed;
                double mY = GTValues.RNG.nextGaussian() * speed;
                double mZ = GTValues.RNG.nextGaussian() * speed;
                manager.addEffect(DigParticle.landing(
                        worldObj, entityPos.x, entityPos.y, entityPos.z, mX, mY, mZ, atlasSprite, spriteColor));
            }
        }
    }

    public static void addBlockDestroyEffects(
            IBlockState blockState,
            World worldObj,
            BlockPos blockPos,
            TextureAtlasSprite atlasSprite,
            int spriteColor,
            ParticleManager manager) {
        AxisAlignedBB bounds = blockState.getBoundingBox(worldObj, blockPos).offset(blockPos);
        addBlockDestroyEffects(worldObj, bounds, atlasSprite, spriteColor, manager);
    }

    public static void addHitEffects(
            IBlockState blockState,
            World worldObj,
            RayTraceResult target,
            TextureAtlasSprite atlasSprite,
            int spriteColor,
            ParticleManager manager) {
        AxisAlignedBB bounds = getBoundingBox(blockState, worldObj, target);
        addBlockHitEffects(worldObj, bounds, target.sideHit, atlasSprite, spriteColor, manager);
    }

    private static AxisAlignedBB getBoundingBox(IBlockState blockState, World world, RayTraceResult target) {
        BlockPos blockPos = target.getBlockPos();
        // the shape the hit names, so that the particles come off the part that was hit
        if (BlockHit.of(target) instanceof BlockHit hit) {
            return hit.box().offset(blockPos);
        }
        return blockState.getBoundingBox(world, blockPos).offset(blockPos);
    }

    /**
     * One particle off the face {@code side} of {@code bounds}, as the game makes one each tick a player hits a block
     * ({@code ParticleManager.addBlockHitEffects}): at a random point of the face kept a tenth of a block from its
     * edges, a tenth of a block out from it, slowed and shrunk. With no side, the point is inside the bounds.
     */
    public static void addBlockHitEffects(
            World world,
            AxisAlignedBB bounds,
            EnumFacing side,
            TextureAtlasSprite icon,
            int spriteColor,
            ParticleManager particleManager) {
        if (icon == null) return;
        final double margin = 0.1;
        double[] point = new double[3];
        for (EnumFacing.Axis axis : EnumFacing.Axis.values()) {
            double min = edge(bounds, axis, false), max = edge(bounds, axis, true);
            int at = axis.ordinal();
            if (side != null && side.getAxis() == axis) {
                point[at] = side.getAxisDirection() == EnumFacing.AxisDirection.POSITIVE ? max + margin : min - margin;
            } else {
                point[at] = min + margin + world.rand.nextDouble() * (max - min - 2 * margin);
            }
        }
        DigParticle particle = new DigParticle(world, point[0], point[1], point[2], 0, 0, 0, icon, spriteColor);
        particle.multiplyVelocity(0.2F);
        particle.multipleParticleScaleBy(0.6F);
        particleManager.addEffect(particle);
    }

    /**
     * The particles of a broken block, as the game makes them ({@code ParticleManager.addBlockDestroyEffects}): four
     * to a block along each axis, here across {@code bounds} and at least one along each, each at the centre of its
     * cell and thrown away from the centre of the bounds.
     */
    public static void addBlockDestroyEffects(
            World world,
            AxisAlignedBB bounds,
            TextureAtlasSprite icon,
            int spriteColor,
            ParticleManager particleManager) {
        if (icon == null) return;
        int countX = cells(bounds.maxX - bounds.minX);
        int countY = cells(bounds.maxY - bounds.minY);
        int countZ = cells(bounds.maxZ - bounds.minZ);
        Vec3d middle = bounds.getCenter();
        for (int a = 0; a < countX; a++) {
            double x = bounds.minX + (bounds.maxX - bounds.minX) * (a + 0.5) / countX;
            for (int b = 0; b < countY; b++) {
                double y = bounds.minY + (bounds.maxY - bounds.minY) * (b + 0.5) / countY;
                for (int c = 0; c < countZ; c++) {
                    double z = bounds.minZ + (bounds.maxZ - bounds.minZ) * (c + 0.5) / countZ;
                    particleManager.addEffect(new DigParticle(
                            world, x, y, z, x - middle.x, y - middle.y, z - middle.z, icon, spriteColor));
                }
            }
        }
    }

    private static double edge(AxisAlignedBB bounds, EnumFacing.Axis axis, boolean upper) {
        return switch (axis) {
            case X -> upper ? bounds.maxX : bounds.minX;
            case Y -> upper ? bounds.maxY : bounds.minY;
            case Z -> upper ? bounds.maxZ : bounds.minZ;
        };
    }

    /** How many particles a broken block makes along a length: four to a block, and at least one. */
    private static int cells(double length) {
        return Math.max(1, (int) Math.ceil(length * 4));
    }

    /**
     * The game's block-breaking particle, drawn from a given sprite and tinted with a given colour instead of taking both
     * from a block state. GregTech's machines and pipes draw from their own textures, which no block state names.
     */
    public static final class DigParticle extends ParticleDigging {

        /**
         * A particle as the game makes one for breaking, hitting or running over a block: the game adds a random push to
         * the given motion.
         */
        public DigParticle(
                World world,
                double x,
                double y,
                double z,
                double motionX,
                double motionY,
                double motionZ,
                TextureAtlasSprite sprite,
                int color) {
            super(world, x, y, z, motionX, motionY, motionZ, Blocks.STONE.getDefaultState());
            setParticleTexture(sprite);
            // the game lights the particle by its block, which it must be given; stone does not tint it
            setBlockPos(new BlockPos(x, y, z));
            setRBGColorF((color >> 16 & 255) / 255.0F, (color >> 8 & 255) / 255.0F, (color & 255) / 255.0F);
        }

        /**
         * A particle as the game makes one when an entity lands on a block: it moves exactly as given, with no random push.
         */
        public static DigParticle landing(
                World world,
                double x,
                double y,
                double z,
                double motionX,
                double motionY,
                double motionZ,
                TextureAtlasSprite sprite,
                int color) {
            DigParticle particle = new DigParticle(world, x, y, z, 0, 0, 0, sprite, color);
            particle.motionX = motionX;
            particle.motionY = motionY;
            particle.motionZ = motionZ;
            return particle;
        }
    }
}
