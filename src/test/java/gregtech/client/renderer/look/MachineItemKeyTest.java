package gregtech.client.renderer.look;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

import gregtech.Bootstrap;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.util.GTUtility;
import gregtech.common.metatileentities.electric.MetaTileEntityHull;
import java.util.List;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** What the model of an opted-in machine's item is kept under. */
class MachineItemKeyTest {

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
    }

    private final ItemLooks<Object, IBakedModel> items = new ItemLooks<>();
    private int drawings;

    @Test
    void anotherTagIsAnotherDrawingAndTheSameTagTheSameOne() {
        Painted machine = new Painted();
        IBakedModel first = kept(machine, stack("a"));
        assertSame(first, kept(machine, stack("a")), "an equal tag on another stack");
        assertNotSame(first, kept(machine, stack("b")));
        assertEquals(2, drawings);
    }

    @Test
    void anotherPaintingColourIsAnotherDrawingUnderTheSameTag() {
        Painted machine = new Painted();
        IBakedModel first = kept(machine, stack("a"));
        machine.colour = 0x00FF00;
        assertNotSame(first, kept(machine, stack("a")));
        machine.colour = 0xFF0000;
        assertSame(first, kept(machine, stack("a")));
        assertEquals(2, drawings);
    }

    private IBakedModel kept(MetaTileEntity machine, ItemStack stack) {
        machine.setRenderContextStack(stack);
        return MachineItemModel.kept(items, machine, stack, () -> {
            drawings++;
            return LookItemModel.drawn(List.of(), null);
        });
    }

    private static ItemStack stack(String mark) {
        ItemStack stack = new ItemStack(Items.IRON_INGOT);
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString("mark", mark);
        stack.setTagCompound(tag);
        return stack;
    }

    /** An addon's machine that paints from more than the stack. */
    private static final class Painted extends MetaTileEntityHull {

        int colour = 0xFF0000;

        Painted() {
            super(GTUtility.gregtechId("painted_key_test"), 1);
        }

        @Override
        public int getPaintingColorForRendering() {
            return colour;
        }
    }
}
