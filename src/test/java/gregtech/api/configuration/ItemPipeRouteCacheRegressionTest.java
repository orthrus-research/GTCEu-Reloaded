package gregtech.api.configuration;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.api.cover.CoverDefinition;
import gregtech.api.pipenet.WorldPipeGraphs;
import gregtech.api.util.GTUtility;
import gregtech.common.covers.CoverItemFilter;
import gregtech.common.covers.ItemFilterMode;
import gregtech.common.pipelike.itempipe.ItemPipeType;
import gregtech.common.pipelike.itempipe.net.ItemNetHandler;
import gregtech.common.pipelike.itempipe.tile.TileEntityItemPipe;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumFacing;
import net.minecraftforge.items.CapabilityItemHandler;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** How the routes of an item pipe keep up with what stands at its faces and with the covers and faces on them. */
public class ItemPipeRouteCacheRegressionTest {

    private static final ItemStack COBBLE = new ItemStack(Blocks.COBBLESTONE);

    @BeforeAll
    static void bootstrap() {
        ItemPipeTransportFixture.bootstrap();
    }

    private static int refused(IItemHandler handler) {
        return handler.insertItem(0, COBBLE.copy(), false).getCount();
    }

    @Test
    void oppositeIngressFacesKeepIndependentRoutes() {
        ItemPipeTransportFixture fixture = new ItemPipeTransportFixture(0);
        IItemHandler east = fixture.pipe.getCapability(CapabilityItemHandler.ITEM_HANDLER_CAPABILITY, EnumFacing.EAST);
        assertNotSame(fixture.input, east);
        assertEquals(0, refused(fixture.input));
        assertEquals(1, fixture.destination.getStackInSlot(0).getCount(), "what comes in at the west leaves east");
        assertTrue(fixture.source.getStackInSlot(0).isEmpty());
        assertEquals(0, refused(east));
        assertEquals(1, fixture.source.getStackInSlot(0).getCount(), "and what comes in at the east leaves west");
        assertEquals(1, fixture.destination.getStackInSlot(0).getCount());
    }

    /** An inventory that starts to offer a handler tells nobody; every pipe looks round every 200 ticks. */
    @Test
    void anInventoryThatStartsOfferingAHandlerIsFoundWhenThePipesNextLookRound() {
        ItemPipeTransportFixture fixture = new ItemPipeTransportFixture(0);
        fixture.endpoint.enabled = false;
        WorldPipeGraphs.tick(fixture.world);
        assertEquals(1, refused(fixture.input));
        fixture.endpoint.enabled = true;
        fixture.time(199);
        WorldPipeGraphs.tick(fixture.world);
        assertEquals(1, refused(fixture.input), "not on a tick between two looks");
        fixture.time(200);
        WorldPipeGraphs.tick(fixture.world);
        assertEquals(0, refused(fixture.input));
        assertEquals(1, fixture.destination.getStackInSlot(0).getCount());
    }

    @Test
    void anotherInventoryThatStartsOfferingIsFoundThoughOneAlreadyTakesItems() {
        ItemPipeTransportFixture fixture = new ItemPipeTransportFixture(0);
        ItemStackHandler second = new ItemStackHandler(1);
        ItemPipeTransportFixture.Inventory later = fixture.output(EnumFacing.SOUTH, second);
        later.enabled = false;
        WorldPipeGraphs.tick(fixture.world);
        fixture.destination.setStackInSlot(0, new ItemStack(Blocks.DIRT, 64));
        assertEquals(1, refused(fixture.input), "the one inventory that offers a handler is full");
        later.enabled = true;
        assertEquals(1, refused(fixture.input));
        fixture.time(200);
        WorldPipeGraphs.tick(fixture.world);
        assertEquals(0, refused(fixture.input));
        assertEquals(1, second.getStackInSlot(0).getCount());
    }

    @Test
    void aClockSetBackDoesNotKeepAPipeFromLookingRoundOrFromDelivering() {
        ItemPipeTransportFixture fixture = new ItemPipeTransportFixture(0);
        fixture.time(100_000);
        assertEquals(0, refused(fixture.input));
        fixture.endpoint.enabled = false;
        fixture.time(100_200);
        WorldPipeGraphs.tick(fixture.world);
        assertEquals(1, refused(fixture.input));
        fixture.endpoint.enabled = true;
        fixture.time(0);
        WorldPipeGraphs.tick(fixture.world);
        assertEquals(0, refused(fixture.input));
        assertEquals(2, fixture.destination.getStackInSlot(0).getCount());
    }

    @Test
    void disappearingEndpointRejectsWithoutUsingAnAbsentHandler() {
        ItemPipeTransportFixture fixture = new ItemPipeTransportFixture(0);
        assertEquals(0, refused(fixture.input));
        fixture.endpoint.enabled = false;
        assertEquals(1, refused(fixture.input));
        assertEquals(1, fixture.destination.getStackInSlot(0).getCount());
    }

    @Test
    void unsidedInsertionIsRejected() {
        ItemPipeTransportFixture fixture = new ItemPipeTransportFixture(0);
        assertEquals(1, refused(new ItemNetHandler(fixture.pipe, null)));
        assertEquals(0, refused(fixture.input), "though the same pipe delivers what comes in at a face");
    }

    private static TileEntityItemPipe secondPipeBeforeTheDestination(ItemPipeTransportFixture fixture) {
        TileEntityItemPipe output = new TileEntityItemPipe();
        fixture.world.put(ItemPipeTransportFixture.POS.east(), output, fixture.block.getDefaultState());
        output.setPipeData(fixture.block, ItemPipeType.NORMAL, gregtech.api.unification.material.Materials.Tin);
        fixture.world.put(
                output.getPos().east(),
                new ItemPipeTransportFixture.Inventory(fixture.destination),
                Blocks.CHEST.getDefaultState());
        output.setConnection(EnumFacing.WEST, true, false);
        output.setConnection(EnumFacing.EAST, true, false);
        return output;
    }

    @Test
    void changingFilterModeTakesEffectOnTheNextInsert() {
        ItemPipeTransportFixture fixture = new ItemPipeTransportFixture(0);
        secondPipeBeforeTheDestination(fixture);
        CoverDefinition definition = new CoverDefinition(
                GTUtility.gregtechId("transport_regression_filter"),
                (def, holder, side) -> new CoverItemFilter(def, holder, side, "test", null) {

                    @Override
                    public boolean testItemStack(ItemStack stack) {
                        return false;
                    }
                },
                ItemStack.EMPTY);
        CoverItemFilter filter =
                (CoverItemFilter) definition.createCover(fixture.pipe.getCoverableImplementation(), EnumFacing.EAST);
        fixture.pipe.getCoverableImplementation().addCover(EnumFacing.EAST, filter);
        filter.setFilterMode(ItemFilterMode.FILTER_INSERT);
        assertEquals(0, refused(fixture.input), "a filter of what comes in lets by what leaves its pipe");
        filter.setFilterMode(ItemFilterMode.FILTER_EXTRACT);
        assertEquals(1, refused(fixture.input), "a filter of what leaves does not");
        filter.setFilterMode(ItemFilterMode.FILTER_INSERT);
        assertEquals(0, refused(fixture.input));
        assertEquals(2, fixture.destination.getStackInSlot(0).getCount());
    }

    @Test
    void aFaceBlockedOnAPipeOfAnotherColourStopsTheRoutesThroughItAtOnce() {
        ItemPipeTransportFixture fixture = new ItemPipeTransportFixture(0);
        TileEntityItemPipe output = secondPipeBeforeTheDestination(fixture);
        fixture.pipe.setPaintingColor(0xFF0000);
        output.setPaintingColor(0x0000FF);
        assertEquals(0, refused(fixture.input));
        output.setFaceBlocked(EnumFacing.WEST, true);
        assertEquals(1, refused(fixture.input));
        assertEquals(1, fixture.destination.getStackInSlot(0).getCount());
        output.setFaceBlocked(EnumFacing.WEST, false);
        assertEquals(0, refused(fixture.input));
    }
}
