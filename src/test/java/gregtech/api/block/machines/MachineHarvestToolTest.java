package gregtech.api.block.machines;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.authlib.GameProfile;
import gregtech.BootstrapExtension;
import gregtech.api.items.toolitem.IGTTool;
import gregtech.api.items.toolitem.ToolClasses;
import gregtech.api.metatileentity.MetaTileEntityHolder;
import gregtech.api.unification.material.Material;
import gregtech.api.unification.material.Materials;
import gregtech.api.util.GTUtility;
import gregtech.api.util.world.DummyWorld;
import gregtech.common.items.ToolItems;
import gregtech.common.metatileentities.storage.MetaTileEntityCrate;
import java.lang.reflect.Proxy;
import java.util.UUID;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** Which tools harvest a machine: its own harvest tool decides, though a state alone answers the wrench. */
@ExtendWith(BootstrapExtension.class)
class MachineHarvestToolTest {

    private static BlockMachine block;
    private static EntityPlayer player;

    @BeforeAll
    static void setup() {
        block = new BlockMachine();
        player = new EntityPlayer(DummyWorld.INSTANCE, new GameProfile(new UUID(0, 6), "harvest_test")) {

            @Override
            public boolean isSpectator() {
                return false;
            }

            @Override
            public boolean isCreative() {
                return false;
            }
        };
    }

    @Test
    void anAxeMachineIsHarvestedWithAnAxeAndNotWithAWrench() {
        IBlockAccess world = crate(Materials.Wood);
        assertTrue(harvests(world, ToolItems.AXE));
        assertFalse(harvests(world, ToolItems.WRENCH));
    }

    @Test
    void aWrenchMachineIsHarvestedWithAWrenchAndNotWithAnAxe() {
        IBlockAccess world = crate(Materials.Steel);
        assertTrue(harvests(world, ToolItems.WRENCH));
        assertFalse(harvests(world, ToolItems.AXE));
    }

    @Test
    void anEmptyHandHarvestsNeither() {
        player.setHeldItem(EnumHand.MAIN_HAND, ItemStack.EMPTY);
        assertFalse(block.canHarvestBlock(crate(Materials.Wood), BlockPos.ORIGIN, player));
        assertFalse(block.canHarvestBlock(crate(Materials.Steel), BlockPos.ORIGIN, player));
    }

    @Test
    void aStateAloneAnswersTheWrench() {
        assertEquals(ToolClasses.WRENCH, block.getHarvestTool(block.getDefaultState()));
        assertEquals(1, block.getHarvestLevel(block.getDefaultState()));
    }

    private static boolean harvests(IBlockAccess world, IGTTool tool) {
        player.setHeldItem(EnumHand.MAIN_HAND, tool.get(Materials.Steel));
        return block.canHarvestBlock(world, BlockPos.ORIGIN, player);
    }

    /** A place with one crate, all that a harvest reads. */
    private static IBlockAccess crate(Material material) {
        MetaTileEntityHolder holder = new MetaTileEntityHolder();
        holder.setMetaTileEntity(new MetaTileEntityCrate(GTUtility.gregtechId("harvest_test"), material, 27, 9));
        IBlockState state = block.getDefaultState();
        return (IBlockAccess) Proxy.newProxyInstance(
                IBlockAccess.class.getClassLoader(), new Class<?>[] {IBlockAccess.class}, (proxy, method, args) -> {
                    if (method.getReturnType() == IBlockState.class) return state;
                    if (method.getReturnType() == TileEntity.class) return holder;
                    throw new UnsupportedOperationException(method.getName());
                });
    }
}
