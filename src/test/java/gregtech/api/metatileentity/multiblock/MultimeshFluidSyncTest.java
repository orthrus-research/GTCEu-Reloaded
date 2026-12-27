package gregtech.api.metatileentity.multiblock;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.GameStateExtension;
import gregtech.api.GregTechAPI;
import gregtech.api.metatileentity.MetaTileEntityHolder;
import gregtech.api.sound.ISoundManager;
import io.netty.buffer.Unpooled;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;
import net.minecraft.network.play.server.SPacketUpdateTileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

/** What a server tells of the fluids in a machine's tanks, and what a client makes of it. */
@ExtendWith(GameStateExtension.class)
class MultimeshFluidSyncTest {

    /** A fluid whose colour its tag gives. */
    private static Fluid dyed;
    /** How often it was asked of its look. */
    private static int asked;

    @BeforeAll
    static void fluid() {
        ResourceLocation still = new ResourceLocation("gregtech", "blocks/test_still");
        dyed = new Fluid("multimesh_test_dyed", still, still) {

            @Override
            public ResourceLocation getStill(FluidStack stack) {
                asked++;
                return super.getStill(stack);
            }

            @Override
            public int getLuminosity(FluidStack stack) {
                asked++;
                return super.getLuminosity(stack);
            }

            @Override
            public int getColor(FluidStack stack) {
                asked++;
                return stack.tag == null ? 0xFFFFFFFF : stack.tag.getInteger("colour");
            }
        };
        FluidRegistry.registerFluid(dyed);
    }

    private static FluidStack water(int amount) {
        return new FluidStack(FluidRegistry.WATER, amount);
    }

    private static FluidStack dyed(int colour, String note) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("colour", colour);
        tag.setString("note", note);
        return new FluidStack(dyed, 1000, tag);
    }

    private static Map<String, FluidStack> tanks(Object... entries) {
        Map<String, FluidStack> tanks = new LinkedHashMap<>();
        for (int i = 0; i < entries.length; i += 2) tanks.put((String) entries[i], (FluidStack) entries[i + 1]);
        return tanks;
    }

    /** Sends what a sender has to tell to a client, and returns the bytes. */
    private static int tell(MultimeshSender sender, MultimeshShown client, Map<String, FluidStack> now) {
        Map<String, FluidStack> changed = sender.changedFluids(now);
        if (changed.isEmpty()) return 0;
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        MultimeshShown.writeFluids(buf, changed);
        int bytes = buf.readableBytes();
        client.receiveFluids(buf);
        assertEquals(0, buf.readableBytes());
        return bytes;
    }

    @Test
    void aFluidIsToldWhenItChangesAndNotForAnAmount() {
        MultimeshSender sender = new MultimeshSender(TestMultiblock.class);
        MultimeshShown client = new MultimeshShown();
        assertTrue(tell(sender, client, tanks("in", water(1000), "out", null)) > 0, "the first time, to name them");
        assertSame(FluidRegistry.WATER, client.fluid("in").getFluid());
        assertNull(client.fluid("out"));
        assertTrue(client.knowsTank("out"));

        assertEquals(0, tell(sender, client, tanks("in", water(1), "out", null)));
        assertEquals(0, tell(sender, client, tanks("in", water(64000), "out", null)));

        assertEquals(
                Map.of("in", 1), amounts(sender.changedFluids(tanks("in", new FluidStack(FluidRegistry.LAVA, 9)))));
    }

    private static Map<String, Integer> amounts(Map<String, FluidStack> changed) {
        Map<String, Integer> amounts = new HashMap<>();
        changed.forEach((name, stack) -> amounts.put(name, stack == null ? 0 : stack.amount));
        return amounts;
    }

    @Test
    void anEmptyTankIsOneWithoutAnEntryOrAnAmount() {
        MultimeshSender sender = new MultimeshSender(TestMultiblock.class);
        MultimeshShown client = new MultimeshShown();
        tell(sender, client, tanks("in", water(1000)));

        tell(sender, client, tanks("in", null));
        assertNull(client.fluid("in"));

        tell(sender, client, tanks("in", water(1000)));
        tell(sender, client, tanks("in", water(0)));
        assertNull(client.fluid("in"), "an amount of nothing");

        tell(sender, client, tanks("in", water(1000)));
        tell(sender, client, tanks());
        assertNull(client.fluid("in"), "no longer given");
        assertEquals(0, tell(sender, client, tanks()), "once");
    }

    @Test
    void aTagIsToldWhenItChangesAndTheFluidIsAskedNothingOfItsLook() {
        MultimeshSender sender = new MultimeshSender(TestMultiblock.class);
        MultimeshShown client = new MultimeshShown();
        int before = asked;
        tell(sender, client, tanks("in", dyed(0xFF0000, "a")));
        assertEquals(0, tell(sender, client, tanks("in", dyed(0xFF0000, "a"))), "an equal tag");
        assertTrue(tell(sender, client, tanks("in", dyed(0xFF0000, "b"))) > 0, "whatever it changes");
        assertEquals("b", client.fluid("in").tag.getString("note"));
        assertEquals(before, asked, "a server asks a fluid nothing of how it looks");
    }

    @Test
    void aStackTheMachineChangesInPlaceIsStillToldAsChanged() {
        MultimeshSender sender = new MultimeshSender(TestMultiblock.class);
        MultimeshShown client = new MultimeshShown();
        FluidStack held = dyed(0xFF0000, "a");
        tell(sender, client, tanks("in", held));
        held.tag.setString("note", "b");
        assertTrue(tell(sender, client, tanks("in", held)) > 0);
    }

    @Test
    void aFluidWithoutAStillSpriteIsSent() {
        Fluid bare = new Fluid("multimesh_test_bare", null, null);
        FluidRegistry.registerFluid(bare);
        MultimeshSender sender = new MultimeshSender(TestMultiblock.class);
        MultimeshShown client = new MultimeshShown();
        assertTrue(tell(sender, client, tanks("in", new FluidStack(bare, 1))) > 0);
        assertEquals(0, tell(sender, client, tanks("in", new FluidStack(bare, 5))));
        assertSame(bare, client.fluid("in").getFluid());
    }

    @Test
    void theValuesAreBoundOnBothSides() {
        Map<String, Float> many = new LinkedHashMap<>();
        for (int i = 0; i < MultimeshShown.VALUES + 8; i++) many.put("v" + i, 1F);
        MultimeshSender sender = new MultimeshSender(TestMultiblock.class);
        assertEquals(MultimeshShown.VALUES, sender.changed(many).size());
        assertEquals(MultimeshShown.VALUES, sender.values().size());
        many.replaceAll((name, value) -> 0.5F);
        assertEquals(MultimeshShown.VALUES, sender.changed(many).size(), "the ones told are still followed");

        Map<String, Integer> written = new LinkedHashMap<>();
        for (int i = 0; i < MultimeshShown.VALUES + 8; i++) written.put("v" + i, 255);
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        MultimeshShown.writeValues(buf, written);
        MultimeshShown client = new MultimeshShown();
        client.receiveValues(buf);
        assertEquals(0, buf.readableBytes());
        assertTrue(client.knows("v" + (MultimeshShown.VALUES - 1)));
        assertFalse(client.knows("v" + MultimeshShown.VALUES));

        buf.clear();
        MultimeshShown.writeValues(buf, Map.of("v0", 0));
        client.receiveValues(buf);
        assertEquals(0, client.value("v0"), "a known name still changes");
    }

    @Test
    void aFluidTheClientDoesNotHaveReadsAsAnEmptyTank() {
        MultimeshShown client = new MultimeshShown();
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        buf.writeVarInt(2);
        buf.writeString("in");
        buf.writeString("a_fluid_of_another_side");
        buf.writeCompoundTag(dyed(1, "x").tag);
        buf.writeString("out");
        buf.writeString("water");
        buf.writeCompoundTag(null);
        client.receiveFluids(buf);
        assertEquals(0, buf.readableBytes());
        assertNull(client.fluid("in"));
        assertTrue(client.knowsTank("in"));
        assertSame(FluidRegistry.WATER, client.fluid("out").getFluid());
    }

    @Test
    void theTanksAndTheirNamesAreBoundOnBothSides() {
        Map<String, FluidStack> many = new LinkedHashMap<>();
        for (int i = 0; i <= MultimeshShown.TANKS; i++) many.put("tank" + i, water(1));
        MultimeshSender sender = new MultimeshSender(TestMultiblock.class);
        many.put("a".repeat(MultimeshShown.NAME + 1), water(1));
        assertEquals(MultimeshShown.TANKS, sender.changedFluids(many).size());

        many.remove("a".repeat(MultimeshShown.NAME + 1));
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        MultimeshShown.writeFluids(buf, many);
        MultimeshShown client = new MultimeshShown();
        client.receiveFluids(buf);
        assertEquals(0, buf.readableBytes());
        assertTrue(client.knowsTank("tank" + (MultimeshShown.TANKS - 1)));
        assertFalse(client.knowsTank("tank" + MultimeshShown.TANKS));
    }

    @Test
    void sixteenFluidsReachAClientAndASeventeenthDoesNot() {
        Map<String, FluidStack> many = new LinkedHashMap<>();
        for (int i = 0; i < 17; i++) many.put("tank" + i, water(1));
        MultimeshSender sender = new MultimeshSender(TestMultiblock.class);
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        MultimeshShown.writeFluids(buf, sender.changedFluids(many));
        MultimeshShown client = new MultimeshShown();
        client.receiveFluids(buf);
        assertEquals(0, buf.readableBytes());
        for (int i = 0; i < 16; i++)
            assertSame(FluidRegistry.WATER, client.fluid("tank" + i).getFluid());
        assertFalse(client.knowsTank("tank16"));
    }

    private static TestMultiblock machine(Path directory, boolean modelled) {
        StructureTestWorld world = new StructureTestWorld(directory);
        BlockPos at = new BlockPos(5, 64, 5);
        TestMultiblock machine =
                TestMultiblock.place(world, at, EnumFacing.NORTH, 1, new String[] {"X"}, new String[] {"S"});
        world.put(at.south(), Blocks.IRON_BLOCK.getDefaultState());
        machine.modelled = modelled;
        machine.checkStructurePattern();
        assertTrue(machine.isStructureFormed());
        return machine;
    }

    private static PacketBuffer initial(TestMultiblock machine) {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        machine.writeInitialSyncData(buf);
        return buf;
    }

    @Test
    void aViewerWhoJoinsLaterIsToldWhatTheTanksHold(@TempDir Path one, @TempDir Path other) {
        TestMultiblock server = machine(one, true);
        server.tanks.put("in", water(500));
        server.sendMultimesh();

        TestMultiblock client = machine(other, true);
        PacketBuffer buf = initial(server);
        client.receiveInitialSyncData(buf);
        assertEquals(0, buf.readableBytes());
        assertSame(FluidRegistry.WATER, client.getMultimeshShown().fluid("in").getFluid());
    }

    @Test
    void aMachineWithoutAModelIsNotAskedForItsFluids(@TempDir Path directory) {
        TestMultiblock machine = machine(directory, false);
        machine.tanks.put("in", water(500));
        for (machine.tick = 0; machine.tick <= 2 * MultimeshSender.VALUES_APART; machine.tick++) {
            machine.sendMultimesh();
        }
        int bytes = initial(machine).readableBytes();
        assertEquals(0, machine.asked);
        machine.tanks.clear();
        assertEquals(bytes, initial(machine).readableBytes());
    }

    /** Hands a client what its server has queued since it was asked last, as the update packet does. */
    private static void pass(TestMultiblock server, TestMultiblock client) {
        SPacketUpdateTileEntity packet = ((MetaTileEntityHolder) server.getHolder()).getUpdatePacket();
        if (packet != null) ((MetaTileEntityHolder) client.getHolder()).onDataPacket(null, packet);
    }

    @Test
    void whatChangesReachesAClientThatWatchesAlsoAfterTheMachineFormsAnew(@TempDir Path one, @TempDir Path other) {
        ISoundManager sounds = GregTechAPI.soundManager;
        // a client stops a machine's sound as it breaks
        GregTechAPI.soundManager = (ISoundManager) Proxy.newProxyInstance(
                ISoundManager.class.getClassLoader(), new Class<?>[] {ISoundManager.class}, (p, m, a) -> null);
        try {
            TestMultiblock server = machine(one, true);
            TestMultiblock client = machine(other, true);
            ((MetaTileEntityHolder) server.getHolder()).getUpdatePacket();
            server.tick = 0;
            server.tanks.put("in", water(500));
            server.sendMultimesh();
            pass(server, client);
            MultimeshShown shown = client.getMultimeshShown();
            assertSame(FluidRegistry.WATER, shown.fluid("in").getFluid());

            server.tanks.put("in", new FluidStack(FluidRegistry.LAVA, 500));
            server.tick += MultimeshSender.VALUES_APART;
            server.sendMultimesh();
            pass(server, client);
            assertSame(FluidRegistry.LAVA, shown.fluid("in").getFluid());

            server.invalidateStructure();
            pass(server, client);
            assertFalse(shown.knowsTank("in"), "forgotten as the structure broke");
            server.structurePattern.clearCache();
            server.checkStructurePattern();
            server.tick += MultimeshSender.VALUES_APART;
            server.sendMultimesh();
            pass(server, client);
            assertSame(FluidRegistry.LAVA, shown.fluid("in").getFluid(), "told again, though the tank is as it was");
        } finally {
            GregTechAPI.soundManager = sounds;
        }
    }

    @Test
    void afterAResetEveryTankIsToldAgain() {
        MultimeshSender sender = new MultimeshSender(TestMultiblock.class);
        sender.changedFluids(tanks("in", water(1)));
        sender.reset();
        assertEquals(Map.of(), sender.fluids());
        assertEquals(1, sender.changedFluids(tanks("in", water(1))).size(), "a client forgets as a structure breaks");
    }

    @Test
    void aChangedTankDoesNotCountAgainstTheBound() {
        MultimeshSender sender = new MultimeshSender(TestMultiblock.class);
        Map<String, FluidStack> tanks = new LinkedHashMap<>();
        for (int i = 0; i < MultimeshShown.TANKS - 1; i++) tanks.put("tank" + i, water(1));
        sender.changedFluids(tanks);
        tanks.replaceAll((name, stack) -> new FluidStack(FluidRegistry.LAVA, 1));
        tanks.put("last", water(1));
        assertEquals(MultimeshShown.TANKS, sender.changedFluids(tanks).size());
    }
}
