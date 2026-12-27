package gregtech.common.metatileentities.multi.multiblockpart.appeng;

import static gregtech.api.util.GTUtility.gregtechId;
import static org.junit.jupiter.api.Assertions.*;

import appeng.api.storage.data.IAEFluidStack;
import appeng.api.storage.data.IAEItemStack;
import gregtech.GameStateExtension;
import gregtech.api.capability.INotifiableHandler;
import gregtech.api.capability.impl.FluidTankList;
import gregtech.api.capability.impl.ItemHandlerList;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntityHolder;
import gregtech.api.metatileentity.SimpleMachineMetaTileEntity;
import gregtech.api.recipes.Recipe;
import gregtech.api.recipes.RecipeInputTake;
import gregtech.api.recipes.RecipeMap;
import gregtech.api.recipes.RecipeMapBuilder;
import gregtech.api.recipes.builders.SimpleRecipeBuilder;
import gregtech.api.util.world.DummyWorld;
import gregtech.common.metatileentities.multi.multiblockpart.appeng.pattern.PatternBufferItems;
import gregtech.common.metatileentities.multi.multiblockpart.appeng.stack.WrappedFluidStack;
import gregtech.common.metatileentities.multi.multiblockpart.appeng.stack.WrappedItemStack;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidTank;
import net.minecraftforge.items.IItemHandlerModifiable;
import net.minecraftforge.items.ItemStackHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** A recipe starts only on inputs it really took, although stocking slots show a copy of the network's stock. */
@ExtendWith(GameStateExtension.class)
class MEStockingTakeTest {

    private static int nextMap;

    private final StockingTestBus bus = new StockingTestBus();
    private final StockingTestHatch hatch = new StockingTestHatch();
    private final ItemStackHandler ordinaryItems = new ItemStackHandler(2);
    private final FluidTank ordinaryFluid = new FluidTank(10_000);
    private RecipeMap<SimpleRecipeBuilder> map;

    @BeforeEach
    void prepare() {
        map = new RecipeMapBuilder<>("stocking_take_" + nextMap++, new SimpleRecipeBuilder())
                .itemInputs(4)
                .itemOutputs(1)
                .fluidInputs(2)
                .fluidOutputs(1)
                .build();
        bus.storage.acceptsInjections = true;
        hatch.storage.acceptsInjections = true;
    }

    @Test
    void aFullTakeUsesExactlyTheRecipesInputs() {
        stock(Items.IRON_INGOT, 0, 10);
        stockWater(5000);
        ordinaryItems.setStackInSlot(0, new ItemStack(Items.GOLD_INGOT, 5));
        ordinaryFluid.fill(new FluidStack(FluidRegistry.LAVA, 900), true);

        assertTrue(take(mixedRecipe()));

        assertEquals(6, stored());
        assertEquals(4000, storedWater());
        assertEquals(3, ordinaryItems.getStackInSlot(0).getCount());
        assertEquals(400, ordinaryFluid.getFluidAmount());
        assertEquals(6, shown(0));
        assertEquals(4000, hatch.slots()[0].getFluidAmount());
    }

    @Test
    void stockThatIsGoneStartsNothing() {
        stock(Items.IRON_INGOT, 0, 4);
        bus.storage.contents.get(0).setStackSize(0);

        assertFalse(take(ironRecipe(4)));

        assertEquals(0, stored());
        assertNull(bus.slots()[0].getStock(), "the slot must stop showing what is gone");
    }

    @Test
    void aShortSlotGivesBackWhatItGave() {
        stock(Items.IRON_INGOT, 0, 10);
        bus.storage.contents.get(0).setStackSize(3);

        assertFalse(take(ironRecipe(4)));

        assertEquals(3, stored());
        assertEquals(3, shown(0));
    }

    @Test
    void aMissingItemReturnsTheFluidAndTheOrdinaryInputs() {
        stock(Items.IRON_INGOT, 0, 10);
        stockWater(5000);
        ordinaryItems.setStackInSlot(0, new ItemStack(Items.GOLD_INGOT, 5));
        ordinaryFluid.fill(new FluidStack(FluidRegistry.LAVA, 900), true);
        bus.storage.contents.get(0).setStackSize(0);

        assertFalse(take(mixedRecipe()));

        assertEquals(5000, storedWater());
        assertEquals(5, ordinaryItems.getStackInSlot(0).getCount());
        assertEquals(900, ordinaryFluid.getFluidAmount());
    }

    @Test
    void ordinaryInputsReturnWhenALaterOrdinarySlotComesUpShort() {
        stock(Items.IRON_INGOT, 0, 4);
        ordinaryItems.setStackInSlot(0, new ItemStack(Items.GOLD_INGOT, 5));
        ordinaryFluid.fill(new FluidStack(FluidRegistry.LAVA, 900), true);
        ItemStackHandler refusing = new ItemStackHandler(1) {

            @Override
            public ItemStack extractItem(int slot, int amount, boolean simulate) {
                return ItemStack.EMPTY;
            }
        };
        refusing.setStackInSlot(0, new ItemStack(Items.DIAMOND, 1));
        Recipe recipe = map.recipeBuilder()
                .inputs(
                        new ItemStack(Items.IRON_INGOT, 4),
                        new ItemStack(Items.GOLD_INGOT, 2),
                        new ItemStack(Items.DIAMOND))
                .fluidInputs(new FluidStack(FluidRegistry.LAVA, 500))
                .outputs(new ItemStack(Items.APPLE))
                .EUt(1)
                .duration(1)
                .build()
                .getResult();

        assertFalse(recipe.matches(
                true,
                new ItemHandlerList(List.of(ordinaryItems, busItems(), refusing)),
                new FluidTankList(false, ordinaryFluid)));

        assertEquals(4, stored());
        assertEquals(5, ordinaryItems.getStackInSlot(0).getCount());
        assertEquals(900, ordinaryFluid.getFluidAmount());
        assertEquals(1, refusing.getStackInSlot(0).getCount());
    }

    @Test
    void ordinaryMEInputsTakeTheirOwnStockBack() {
        var inputBus = new MetaTileEntityMEInputBus(gregtechId("take_test_bus")).getAEItemHandler();
        var inputHatch = new MetaTileEntityMEInputHatch(gregtechId("take_test_hatch")).getAEFluidHandler();
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("grade", 3);
        inputBus.getInventory()[0].setStock(iron(200));
        inputHatch.getInventory()[0].setStock(
                WrappedFluidStack.fromFluidStack(new FluidStack(FluidRegistry.WATER, 1000, tag)));
        ItemStackHandler patternItems = new PatternBufferItems(1, Integer.MAX_VALUE, true, null, (slot, stack) -> true);
        ((PatternBufferItems) patternItems).returnStock(0, new ItemStack(Items.GOLD_INGOT, 100));
        RecipeInputTake take = new RecipeInputTake();

        assertTrue(take.takeItem(inputBus, 0, 150));
        assertTrue(take.takeFluid(inputHatch.getInventory()[0], 1000));
        assertTrue(take.takeItem(patternItems, 0, 100));
        assertFalse(take.takeItem(ordinaryItems, 0, 1));
        take.giveBack();

        assertEquals(200, inputBus.getStackInSlot(0).getCount());
        assertEquals(new FluidStack(FluidRegistry.WATER, 1000, tag), inputHatch.getInventory()[0].getFluid());
        assertEquals(1000, inputHatch.getInventory()[0].getFluidAmount());
        assertEquals(100, patternItems.getStackInSlot(0).getCount());
    }

    @Test
    void tanksThatRefuseFillingTakeTheirOwnFluidBack() {
        FluidTank tank = new FluidTank(new FluidStack(FluidRegistry.WATER, 800), 1000);
        tank.setCanFill(false);
        RecipeInputTake take = new RecipeInputTake();

        assertTrue(take.takeFluid(new FluidTankList(false, tank).getFluidTanks().get(0), 500));
        take.giveBack();

        assertEquals(800, tank.getFluidAmount());
    }

    @Test
    void twoPartsOnOneNetworkShareItsStock() {
        stock(Items.IRON_INGOT, 0, 4);
        StockingTestBus other = new StockingTestBus();
        other.storage.acceptsInjections = true;
        other.storage.contents.add(bus.storage.contents.get(0));
        other.slots()[0].setConfig(iron(1));
        other.syncME();
        Recipe recipe = ironRecipe(8);
        assertTrue(recipe.matches(
                false,
                new ItemHandlerList(List.of(busItems(), (IItemHandlerModifiable) other.itemAbility())),
                new FluidTankList(false)));

        assertFalse(recipe.matches(
                true,
                new ItemHandlerList(List.of(busItems(), (IItemHandlerModifiable) other.itemAbility())),
                new FluidTankList(false)));

        assertEquals(4, stored());
    }

    @Test
    void twoMachinesInOneTickMakeOneRecipeFromOneStock() {
        stock(Items.IRON_INGOT, 0, 4);
        StockingTestBus other = new StockingTestBus();
        other.storage.contents.add(bus.storage.contents.get(0));
        other.slots()[0].setConfig(iron(1));
        other.syncME();
        Recipe recipe = ironRecipe(4);

        assertTrue(take(recipe));
        assertFalse(recipe.matches(
                true,
                new ItemHandlerList(List.of((IItemHandlerModifiable) other.itemAbility())),
                new FluidTankList(false)));

        assertEquals(0, stored());
    }

    @Test
    void aNetworkGoneBetweenCheckAndTakeStartsNothing() {
        stock(Items.IRON_INGOT, 0, 4);
        Recipe recipe = ironRecipe(4);
        assertTrue(recipe.matches(false, new ItemHandlerList(List.of(busItems())), new FluidTankList(false)));
        bus.monitorAvailable = false;

        assertFalse(take(recipe));

        assertEquals(4, stored());
    }

    @Test
    void stockTheNetworkRefusesToTakeBackIsHeldSavedAndReturned() {
        stock(Items.IRON_INGOT, 0, 10);
        bus.storage.contents.get(0).setStackSize(3);
        bus.storage.injectionLimit = 1;

        assertFalse(take(ironRecipe(4)));
        assertEquals(1, stored());

        NBTTagCompound saved = bus.writeToNBT(new NBTTagCompound());
        StockingTestBus loaded = new StockingTestBus();
        loaded.storage.acceptsInjections = true;
        loaded.readFromNBT(saved);
        loaded.advance(40);

        assertEquals(1, loaded.storage.contents.size());
        assertEquals(2, loaded.storage.contents.get(0).getStackSize());
        assertTrue(loaded.flushInventory().isEmpty(), "nothing may be returned twice");
    }

    @Test
    void heldItemsServeTheNextRecipeFirst() {
        stock(Items.IRON_INGOT, 0, 10);
        bus.storage.contents.get(0).setStackSize(3);
        bus.storage.injectionLimit = 0;
        assertFalse(take(ironRecipe(4)));
        assertEquals(0, stored());

        bus.storage.contents.get(0).setStackSize(1);
        bus.syncME();
        assertEquals(4, shown(0));
        assertTrue(take(ironRecipe(4)));

        assertEquals(0, stored());
        assertTrue(bus.flushInventory().isEmpty());
    }

    @Test
    void heldItemsDropWithABrokenBus() {
        stock(Items.IRON_INGOT, 0, 10);
        bus.storage.contents.get(0).setStackSize(3);
        bus.storage.injectionLimit = 0;
        assertFalse(take(ironRecipe(4)));

        List<ItemStack> drops = new ArrayList<>();
        bus.clearMachineInventory(drops);

        assertEquals(1, drops.size());
        assertEquals(Items.IRON_INGOT, drops.get(0).getItem());
        assertEquals(3, drops.get(0).getCount());
    }

    @Test
    void heldFluidTravelsWithACarriedHatch() {
        stockWater(5000);
        hatch.storage.contents.get(0).setStackSize(300);
        hatch.storage.injectionLimit = 0;
        assertFalse(take(waterRecipe(1000)));
        hatch.onRemoval();
        NBTTagCompound dropped = new NBTTagCompound();
        hatch.writeItemStackData(dropped);

        StockingTestHatch placed = new StockingTestHatch();
        placed.storage.acceptsInjections = true;
        placed.initFromItemStackData(dropped);
        placed.advance(40);

        assertEquals(1, placed.storage.contents.size());
        assertEquals(300, placed.storage.contents.get(0).getStackSize());
    }

    @Test
    void askingWithoutTakingChangesNothing() {
        stock(Items.IRON_INGOT, 0, 10);
        stockWater(5000);

        assertEquals(4, busItems().extractItem(0, 4, true).getCount());
        assertEquals(1000, hatch.slots()[0].drain(1000, false).amount);

        assertEquals(10, shown(0));
        assertEquals(5000, hatch.slots()[0].getFluidAmount());
        assertEquals(10, stored());
    }

    @Test
    void aRefusedMachineStartsWhenTheStockReturns() {
        Recipe recipe = ironRecipe(4);
        assertTrue(map.compileRecipe(recipe));
        StockedMachineLogic logic = machine();
        stock(Items.IRON_INGOT, 0, 4);
        bus.storage.contents.get(0).setStackSize(0);

        logic.search();
        assertFalse(logic.isActive());
        logic.search();
        assertFalse(logic.isActive());

        bus.storage.contents.get(0).setStackSize(4);
        bus.advance(200);
        assertTrue(logic.mayStart(), "the returned stock must wake the machine");
        logic.search();

        assertTrue(logic.isActive());
        assertEquals(0, stored());
    }

    /** A machine whose only input is the stocking bus. */
    private StockedMachineLogic machine() {
        MetaTileEntityHolder holder = new MetaTileEntityHolder();
        MetaTileEntity machine = holder.setMetaTileEntity(
                new SimpleMachineMetaTileEntity(gregtechId("stocking_take_machine"), map, null, 1, false));
        holder.setWorld(DummyWorld.INSTANCE);
        ((INotifiableHandler) bus.itemAbility()).addNotifiableMetaTileEntity(machine);
        return new StockedMachineLogic(machine, map, busItems());
    }

    private boolean take(Recipe recipe) {
        return recipe.matches(
                true,
                new ItemHandlerList(List.of(ordinaryItems, busItems())),
                new FluidTankList(false, ordinaryFluid, hatch.slots()[0]));
    }

    private IItemHandlerModifiable busItems() {
        return (IItemHandlerModifiable) bus.itemAbility();
    }

    private void stock(Item item, int slot, int amount) {
        IAEItemStack stack = WrappedItemStack.fromItemStack(new ItemStack(item, amount));
        bus.storage.contents.add(stack);
        bus.slots()[slot].setConfig(stack.copy().setStackSize(1));
        bus.syncME();
        assertEquals(amount, shown(slot));
    }

    private void stockWater(int amount) {
        IAEFluidStack stack = WrappedFluidStack.fromFluidStack(new FluidStack(FluidRegistry.WATER, amount));
        hatch.storage.contents.add(stack);
        hatch.slots()[0].setConfig(stack.copy().setStackSize(1));
        hatch.syncME();
        assertEquals(amount, hatch.slots()[0].getFluidAmount());
    }

    /** What the bus's network has of all types; an emptied entry stays in its list. */
    private long stored() {
        return bus.storage.contents.stream()
                .mapToLong(IAEItemStack::getStackSize)
                .sum();
    }

    private long storedWater() {
        return hatch.storage.contents.stream()
                .mapToLong(IAEFluidStack::getStackSize)
                .sum();
    }

    private long shown(int slot) {
        IAEItemStack stock = bus.slots()[slot].getStock();
        return stock == null ? 0 : stock.getStackSize();
    }

    private static IAEItemStack iron(int amount) {
        return WrappedItemStack.fromItemStack(new ItemStack(Items.IRON_INGOT, amount));
    }

    private Recipe ironRecipe(int amount) {
        return map.recipeBuilder()
                .inputs(new ItemStack(Items.IRON_INGOT, amount))
                .outputs(new ItemStack(Items.APPLE))
                .EUt(1)
                .duration(100)
                .build()
                .getResult();
    }

    private Recipe waterRecipe(int amount) {
        return map.recipeBuilder()
                .fluidInputs(new FluidStack(FluidRegistry.WATER, amount))
                .outputs(new ItemStack(Items.APPLE))
                .EUt(1)
                .duration(100)
                .build()
                .getResult();
    }

    private Recipe mixedRecipe() {
        return map.recipeBuilder()
                .inputs(new ItemStack(Items.IRON_INGOT, 4), new ItemStack(Items.GOLD_INGOT, 2))
                .fluidInputs(new FluidStack(FluidRegistry.WATER, 1000), new FluidStack(FluidRegistry.LAVA, 500))
                .outputs(new ItemStack(Items.APPLE))
                .EUt(1)
                .duration(100)
                .build()
                .getResult();
    }
}
