package gregtech.api.configuration;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.api.cover.Cover;
import gregtech.api.cover.CoverBase;
import gregtech.api.cover.CoverDefinition;
import gregtech.api.metatileentity.MetaTileEntityHolder;
import gregtech.api.metatileentity.ServedUpdates;
import gregtech.api.metatileentity.SimpleMachineMetaTileEntity;
import gregtech.api.metatileentity.SyncedTileEntityBase;
import gregtech.api.recipes.RecipeMap;
import gregtech.api.recipes.RecipeMapBuilder;
import gregtech.api.recipes.builders.SimpleRecipeBuilder;
import gregtech.api.unification.material.Materials;
import gregtech.api.unification.material.properties.ItemPipeProperties;
import gregtech.api.util.GTUtility;
import gregtech.common.multimesh.MultimeshSync;
import gregtech.common.pipelike.cable.tile.TileEntityCable;
import gregtech.common.pipelike.itempipe.BlockItemPipe;
import gregtech.common.pipelike.itempipe.ItemPipeType;
import gregtech.common.pipelike.itempipe.tile.TileEntityItemPipe;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;
import net.minecraft.network.play.server.SPacketUpdateTileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A tick's updates of many tile entities leave in one packet, and each is read back by its own tile entity. */
class ChunkUpdatesTest {

    private static final int VALUE = 1000;
    private static final BlockPos AT = new BlockPos(3, 64, 3);

    private static RecipeMap<SimpleRecipeBuilder> recipeMap;
    private static BlockItemPipe itemBlock;

    private ConfigurationTestWorld server;
    private ConfigurationTestWorld client;
    private ServedUpdates served;

    @BeforeAll
    static void bootstrap() {
        PipeFamilyTestSupport.bootstrap();
        recipeMap = new RecipeMapBuilder<>("chunk_updates_test", new SimpleRecipeBuilder()).build();
        itemBlock = new BlockItemPipe(ItemPipeType.NORMAL, Materials.Tin.getRegistry());
        itemBlock.addPipeMaterial(Materials.Tin, new ItemPipeProperties(4096, 0.5f));
    }

    @BeforeEach
    void serve() {
        server = new ConfigurationTestWorld();
        client = new ConfigurationTestWorld();
        served = new ServedUpdates(server, false);
    }

    @AfterEach
    void stop() {
        served.close();
    }

    @Test
    void manyTileEntitiesGoInOnePacket() {
        List<Tile> shown = new ArrayList<>();
        List<Tile> tiles = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            tiles.add(tile(server, AT.add(i, 0, 0)));
            shown.add(tile(client, AT.add(i, 0, 0)));
        }
        for (int i = 0; i < tiles.size(); i++) {
            tiles.get(i).set(i);
            tiles.get(i).set(i + 100);
        }

        List<byte[]> packets = served.tick();
        assertEquals(1, packets.size());
        assertEquals(List.of(), ServedUpdates.deliver(packets.get(0), client));
        for (int i = 0; i < shown.size(); i++) assertEquals(List.of(i, i + 100), shown.get(i).read);
        assertEquals(List.of(), served.tick());
    }

    @Test
    void aMachineACoverAPipeAndACableOfOneChunkGoInOnePacket() {
        BlockPos cableAt = AT.east(2);
        BlockPos pipeAt = AT.east(4);
        SimpleMachineMetaTileEntity machine = machine(server, AT);
        SimpleMachineMetaTileEntity shownMachine = machine(client, AT);
        TileEntityCable cable = PipeFamilyTestSupport.cable(server, cableAt);
        TileEntityCable shownCable = PipeFamilyTestSupport.cable(client, cableAt);
        TileEntityItemPipe pipe = pipe(server, pipeAt);
        TileEntityItemPipe shownPipe = pipe(client, pipeAt);
        List<Integer> coverRead = new ArrayList<>();
        Cover cover = cover(pipe, new ArrayList<>());
        cover(shownPipe, coverRead);
        served.tick();

        machine.setPaintingColor(0x112233);
        cable.setPaintingColor(0x445566);
        pipe.setPaintingColor(0x778899);
        cover.writeCustomData(VALUE, buf -> buf.writeInt(7));

        List<byte[]> packets = served.tick();
        assertEquals(1, packets.size());
        assertEquals(List.of(), ServedUpdates.deliver(packets.get(0), client));
        assertEquals(0x112233, shownMachine.getPaintingColor());
        assertEquals(0x445566, shownCable.getPaintingColor());
        assertEquals(0x778899, shownPipe.getPaintingColor());
        assertEquals(List.of(7), coverRead);
    }

    @Test
    void cubesAboveEachOtherInOneColumnBothArrive() {
        served.close();
        served = new ServedUpdates(server, true);
        Tile below = tile(server, AT.down(96));
        Tile above = tile(server, AT.up(32));
        Tile shownBelow = tile(client, below.getPos());
        Tile shownAbove = tile(client, above.getPos());
        below.set(1);
        above.set(2);

        List<byte[]> packets = served.tick();
        assertEquals(1, packets.size());
        ServedUpdates.deliver(packets.get(0), client);
        assertEquals(List.of(1), shownBelow.read);
        assertEquals(List.of(2), shownAbove.read);
    }

    @Test
    void whatIsWrittenWithinATickWaitsForTheNext() {
        Tile tile = tile(server, AT);
        Tile shown = tile(client, AT);
        tile.set(1);
        served.startTick();
        tile.set(2);
        ServedUpdates.deliver(served.endTick().get(0), client);
        assertEquals(List.of(1), shown.read);
        ServedUpdates.deliver(served.tick().get(0), client);
        assertEquals(List.of(1, 2), shown.read);
    }

    @Test
    void aPipeThatBecomesATickingPipeBetweenSealAndSendKeepsItsUpdates() {
        TileEntityItemPipe pipe = pipe(server, AT);
        TileEntityItemPipe shown = pipe(client, AT);
        served.tick();

        pipe.setPaintingColor(0x111111);
        served.startTick();
        TileEntityItemPipe ticking = (TileEntityItemPipe) pipe.setSupportsTicking();
        assertNotSame(pipe, ticking);
        ticking.setPaintingColor(0x222222);

        List<byte[]> packets = served.endTick();
        assertEquals(1, packets.size());
        assertEquals(List.of(), ServedUpdates.deliver(packets.get(0), client));
        assertEquals(0x111111, shown.getPaintingColor(), "what was due from the old tile goes");
        ServedUpdates.deliver(served.tick().get(0), client);
        assertEquals(0x222222, shown.getPaintingColor());
        assertEquals(List.of(), served.tick());
    }

    @Test
    void aTileEntityReplacedInATickSendsOnlyWhatItsReplacementQueued() {
        Tile before = tile(server, AT);
        Tile shown = tile(client, AT);
        before.set(1);
        served.startTick();
        Tile after = tile(server, AT);
        after.set(2);

        assertEquals(List.of(), served.endTick());
        ServedUpdates.deliver(served.tick().get(0), client);
        assertEquals(List.of(2), shown.read);
    }

    @Test
    void aTileEntityThatThrowsLeavesTheOthersRight() {
        Tile first = tile(server, AT);
        Tile broken = tile(server, AT.east());
        Tile last = tile(server, AT.east(2));
        Tile shownFirst = tile(client, first.getPos());
        Tile shownBroken = tile(client, broken.getPos());
        Tile shownLast = tile(client, last.getPos());
        shownBroken.broken = true;
        first.set(1);
        broken.set(2);
        last.set(3);

        assertEquals(
                List.of(broken.getPos()), ServedUpdates.deliver(served.tick().get(0), client));
        assertEquals(List.of(1), shownFirst.read);
        assertEquals(List.of(3), shownLast.read);
    }

    @Test
    void anOlderValueThatFollowsANewerOneIsPutRightATickLater() {
        Tile tile = tile(server, AT);
        Tile shown = tile(client, AT);
        tile.set(1);
        served.startTick();
        tile.set(2);
        // the chunk reaches the client with the newer value before the older one does
        shown.value = 2;
        byte[] older = served.endTick().get(0);
        ServedUpdates.deliver(older, client);
        ServedUpdates.deliver(older, client);
        assertEquals(1, shown.value);
        ServedUpdates.deliver(served.tick().get(0), client);
        assertEquals(2, shown.value);
    }

    @Test
    void aServedTileEntityHasNoPacketOfItsOwnAndKeepsItsQueue() {
        Tile tile = tile(server, AT);
        Tile shown = tile(client, AT);
        tile.set(1);

        assertNull(tile.getUpdatePacket());
        ServedUpdates.deliver(served.tick().get(0), client);
        assertEquals(List.of(1), shown.read);
    }

    @Test
    void whatNobodyWatchesIsLetGoAtTheEndOfTheTick() {
        Tile tile = tile(server, AT);
        Tile shown = tile(client, AT);
        served.watched = false;
        for (int i = 0; i < 100; i++) tile.set(i);
        assertEquals(List.of(), served.tick());

        served.watched = true;
        tile.set(100);
        ServedUpdates.deliver(served.tick().get(0), client);
        assertEquals(List.of(100), shown.read);
    }

    @Test
    void aQueueWhoseMarksAreRefusedStopsGrowing() {
        Tile tile = tile(server, AT);
        Tile shown = tile(client, AT);
        served.refusing = true;
        for (int i = 0; i < 1000; i++) tile.set(i);

        served.refusing = false;
        tile.set(1000);
        ServedUpdates.deliver(served.tick().get(0), client);
        assertEquals(257, shown.read.size());
        assertEquals(744, shown.read.get(0), "the newest are the ones kept");
        assertEquals(1000, shown.value);
    }

    @Test
    void theLimitOnRefusedMarksLeavesWhatIsSealed() {
        Tile tile = tile(server, AT);
        Tile shown = tile(client, AT);
        tile.set(0);
        tile.set(1);
        served.startTick();
        served.refusing = true;
        for (int i = 2; i < 1002; i++) tile.set(i);
        ServedUpdates.deliver(served.endTick().get(0), client);
        assertEquals(List.of(0, 1), shown.read);

        shown.read.clear();
        served.refusing = false;
        tile.set(1002);
        ServedUpdates.deliver(served.tick().get(0), client);
        assertEquals(257, shown.read.size());
        assertEquals(746, shown.read.get(0));
        assertEquals(1002, shown.value);
    }

    @Test
    void whatIsAddedFromAnotherTileEntityIsMarked() {
        Tile from = tile(server, AT);
        Tile to = tile(server, AT.east());
        Tile shown = tile(client, to.getPos());
        to.set(1);
        served.startTick();
        from.set(2);
        to.addPacketsFrom(from);

        ServedUpdates.deliver(served.endTick().get(0), client);
        assertEquals(List.of(1), shown.read);
        for (byte[] packet : served.tick()) ServedUpdates.deliver(packet, client);
        assertEquals(List.of(1, 2), shown.read);
    }

    @Test
    void aWorldThatIsNotServedSendsAPacketForEachTileEntity() {
        served.close();
        Tile tile = tile(server, AT);
        Tile shown = tile(client, AT);
        tile.set(1);

        SPacketUpdateTileEntity packet = tile.getUpdatePacket();
        assertNotNull(packet);
        shown.onDataPacket(null, packet);
        assertEquals(List.of(1), shown.read);
        assertNull(tile.getUpdatePacket());
    }

    @Test
    void machineUpdatesLeaveBeforeTheMultimeshesOfTheSameTick() throws Exception {
        EventPriority updates = null;
        for (Method method : Class.forName("dev.orthlib.minecraft.updates.ChunkUpdateService")
                .getDeclaredMethods()) {
            SubscribeEvent subscribe = method.getAnnotation(SubscribeEvent.class);
            if (subscribe != null && List.of(method.getParameterTypes()).contains(TickEvent.WorldTickEvent.class)) {
                updates = subscribe.priority();
            }
        }
        EventPriority multimeshes = MultimeshSync.class
                .getMethod("onWorldTick", TickEvent.WorldTickEvent.class)
                .getAnnotation(SubscribeEvent.class)
                .priority();

        assertNotNull(updates);
        assertTrue(updates.compareTo(multimeshes) < 0);
    }

    private static Tile tile(ConfigurationTestWorld world, BlockPos pos) {
        Tile tile = new Tile();
        world.put(pos, tile, Blocks.STONE.getDefaultState());
        return tile;
    }

    private static TileEntityItemPipe pipe(ConfigurationTestWorld world, BlockPos pos) {
        TileEntityItemPipe pipe = new TileEntityItemPipe();
        world.put(pos, pipe, itemBlock.getDefaultState());
        pipe.setPipeData(itemBlock, ItemPipeType.NORMAL, Materials.Tin);
        return pipe;
    }

    private static SimpleMachineMetaTileEntity machine(ConfigurationTestWorld world, BlockPos pos) {
        SimpleMachineMetaTileEntity machine = new SimpleMachineMetaTileEntity(
                GTUtility.gregtechId("chunk_updates_machine"), recipeMap, null, 1, true);
        MetaTileEntityHolder holder = new MetaTileEntityHolder() {

            {
                setRawMetaTileEntity(machine);
            }
        };
        world.put(pos, holder, Blocks.AIR.getDefaultState());
        return machine;
    }

    /** A cover on the pipe's top, which keeps what it is told. */
    private static Cover cover(TileEntityItemPipe pipe, List<Integer> read) {
        ResourceLocation id = GTUtility.gregtechId("chunk_updates_cover");
        CoverDefinition definition = new CoverDefinition(
                id,
                (def, holder, side) -> new CoverBase(def, holder, side) {

                    @Override
                    public boolean canAttach(@NotNull gregtech.api.cover.CoverableView view, @NotNull EnumFacing face) {
                        return true;
                    }

                    @Override
                    public void renderCover(
                            codechicken.lib.render.CCRenderState state,
                            codechicken.lib.vec.Matrix4 matrix,
                            codechicken.lib.render.pipeline.IVertexOperation[] pipeline,
                            codechicken.lib.vec.Cuboid6 plate,
                            net.minecraft.util.BlockRenderLayer layer) {}

                    @Override
                    public void readCustomData(int discriminator, @NotNull PacketBuffer buf) {
                        read.add(buf.readInt());
                    }
                },
                ItemStack.EMPTY);
        Cover cover = definition.createCover(pipe.getCoverableImplementation(), EnumFacing.UP);
        pipe.getCoverableImplementation().addCover(EnumFacing.UP, cover);
        return cover;
    }

    /** Takes a number at a time, as a machine takes its state. */
    private static final class Tile extends SyncedTileEntityBase {

        final List<Integer> read = new ArrayList<>();
        int value;
        boolean broken;

        void set(int value) {
            this.value = value;
            writeCustomData(VALUE, buf -> buf.writeInt(value));
        }

        @Override
        public void receiveCustomData(int discriminator, @NotNull PacketBuffer buf) {
            value = buf.readInt();
            if (broken) throw new IllegalStateException("broken");
            read.add(value);
        }

        @Override
        public void writeInitialSyncData(@NotNull PacketBuffer buf) {}

        @Override
        public void receiveInitialSyncData(@NotNull PacketBuffer buf) {}
    }
}
