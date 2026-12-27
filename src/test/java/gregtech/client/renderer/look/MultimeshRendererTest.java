package gregtech.client.renderer.look;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.Bootstrap;
import gregtech.GameStateExtension;
import gregtech.api.capability.GregtechDataCodes;
import gregtech.api.metatileentity.multiblock.MultiblockControllerBase;
import gregtech.api.metatileentity.multiblock.MultimeshState;
import gregtech.api.metatileentity.multiblock.StructureTestWorld;
import gregtech.api.metatileentity.multiblock.TestMultiblock;
import io.netty.buffer.Unpooled;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;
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
import org.lwjgl.opengl.GL11;

/** What a client's tick of a controller makes of the tanks and points of its model. */
@ExtendWith(GameStateExtension.class)
class MultimeshRendererTest {

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
        TestMeshes.turnOn();
        Meshes.load(TestMeshes.classpath());
    }

    /** A running client with one machine in it, which notes the fluids whose look it was asked for. */
    static final class Client implements MultimeshRenderer.Source {

        private final MultimeshCatalog catalog;
        private final MultimeshHold hold;
        final List<Fluid> looked = new ArrayList<>();

        Client(BlockPos at) {
            this(at, "multimesh/test", MultimeshFluidTest.model());
        }

        Client(BlockPos at, String name, MultimeshFile model) {
            this(
                    new MultimeshHold(
                            at,
                            EnumFacing.NORTH,
                            EnumFacing.NORTH,
                            false,
                            new ResourceLocation("gregtech", name),
                            1,
                            Map.of()),
                    model);
        }

        Client(MultimeshHold hold, MultimeshFile model) {
            catalog = MultimeshCatalogTest.bake(model, EmissivePolicy.PLAIN);
            this.hold = hold;
        }

        @Override
        public MultimeshHold holdAt(BlockPos controller) {
            return hold;
        }

        @Override
        public MultimeshCatalog catalog(ResourceLocation model) {
            return catalog;
        }

        @Override
        public MultimeshCatalog.Casing casing(MultiblockControllerBase controller) {
            return MultimeshCatalog.Casing.of(side -> List.of());
        }

        @Override
        public MultimeshFluid fluid(FluidStack stack) {
            looked.add(stack.getFluid());
            return MultimeshFluid.of(stack, TestMeshes.Sprite::new, new TestMeshes.Sprite("missingno"));
        }
    }

    static TestMultiblock machine(Path directory) {
        StructureTestWorld world = new StructureTestWorld(directory);
        BlockPos at = new BlockPos(5, 64, 5);
        TestMultiblock machine =
                TestMultiblock.place(world, at, EnumFacing.NORTH, 1, new String[] {"X"}, new String[] {"S"});
        world.put(at.south(), Blocks.IRON_BLOCK.getDefaultState());
        machine.modelled = true;
        machine.checkStructurePattern();
        assertTrue(machine.isStructureFormed());
        return machine;
    }

    /** Tells a machine on a client what its one tank holds, as its server does. */
    private static void tell(TestMultiblock machine, Fluid fluid) {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        buf.writeVarInt(1);
        buf.writeString("in");
        buf.writeString(fluid == null ? "" : FluidRegistry.getFluidName(fluid));
        if (fluid != null) buf.writeCompoundTag((NBTTagCompound) null);
        machine.receiveCustomData(GregtechDataCodes.MULTIMESH_FLUIDS, buf);
    }

    @Test
    void aTickShowsTheFluidATankHoldsNow(@TempDir Path directory) {
        TestMultiblock machine = machine(directory);
        Client client = new Client(machine.getPos());
        MultimeshRenderer renderer = new MultimeshRenderer(machine, client);

        renderer.tick();
        assertFalse(renderer.draws(1), "an empty tank");

        tell(machine, FluidRegistry.WATER);
        renderer.tick();
        assertTrue(renderer.draws(1));
        assertEquals(List.of(FluidRegistry.WATER), client.looked);
        renderer.tick();
        assertEquals(1, client.looked.size(), "made once for a fluid");

        tell(machine, FluidRegistry.LAVA);
        renderer.tick();
        assertEquals(List.of(FluidRegistry.WATER, FluidRegistry.LAVA), client.looked);

        tell(machine, null);
        renderer.tick();
        assertFalse(renderer.draws(1), "emptied");
    }

    @Test
    void aTickTicksThePointsOfAFormedMachine(@TempDir Path directory) {
        TestMultiblock machine = machine(directory);
        MultimeshRenderer renderer = new MultimeshRenderer(machine, new Client(machine.getPos()));

        renderer.tick();
        renderer.tick();
        assertEquals(
                List.of("s (5.5, 65.0, 5.5) (0.0, 1.0, 0.0)", "s (5.5, 65.0, 5.5) (0.0, 1.0, 0.0)"), machine.ticked);
    }

    private static final String QUAD = "[[[0,0,0,0,1024],[0,1024,0,0,0],[1024,1024,0,1024,0],[1024,0,0,1024,1024]]]";

    /** As many faces on a slice as the state's number, and one that stands elsewhere in each state. */
    private static MultimeshFile lamp() {
        StringBuilder body = new StringBuilder();
        String[] states = {"active", "paused", "paused", "idle", "idle", "idle"};
        for (String state : states) {
            if (body.length() > 0) body.append(',');
            body.append("{\"cell\":[1,0,0],\"when\":{\"state\":[\"" + state + "\"]},\"faces\":{\"m\":" + QUAD + "}}");
        }
        String text = "{\"format\":\"orthrus:multimesh/1\",\"front\":\"north\","
                + "\"names\":{\"values\":[],\"places\":[],\"classes\":[],\"tanks\":[],\"points\":[]},"
                + "\"materials\":{\"m\":{\"sprite\":\"gregtech:blocks/own\",\"role\":\"plain\"}},"
                + "\"pieces\":{\"p\":{\"cells\":{\"own\":[[0,0,0]],\"slice\":[[1,0,0]]},\"body\":["
                + body + "],\"moving\":[{\"name\":\"a\",\"light\":[0,1,0],\"motion\":{\"kind\":\"slide\","
                + "\"amount\":[1024,0,0],\"driver\":{\"kind\":\"pose\",\"at\":{\"idle\":0,"
                + "\"active\":1024,\"paused\":512},\"travel\":1}},\"groups\":[{\"faces\":{\"m\":" + QUAD
                + "}}]}],\"points\":[]}},\"sizes\":[{\"count\":[1,1],\"pieces\":[\"p\"]}]}";
        return MultimeshReader.parse(text.getBytes(StandardCharsets.UTF_8));
    }

    static void show(TestMultiblock machine, MultimeshState state, boolean suspended, long seen) {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        buf.writeByte(state.ordinal() | (suspended ? 4 : 0));
        buf.writeVarInt(0);
        buf.writeVarInt(0);
        buf.writeVarLong(seen);
        machine.receiveCustomData(GregtechDataCodes.MULTIMESH_STATUS, buf);
    }

    /** What is drawn after a few ticks: the faces of the state groups, and where the moving face stands. */
    private static String drawn(MultimeshRenderer renderer) {
        for (int i = 0; i < 3; i++) renderer.tick();
        BufferBuilder buffer = new BufferBuilder(4096);
        buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.BLOCK);
        renderer.render(buffer, 0, 0, 0, 1, -1, false);
        buffer.finishDrawing();
        int stride = DefaultVertexFormats.BLOCK.getSize();
        float moved = buffer.getByteBuffer().getFloat((buffer.getVertexCount() - 4) * stride);
        return (buffer.getVertexCount() / 4 - 1) + " at " + moved;
    }

    @Test
    void stateGroupsShowSwitchedOffWorkAsPausedWhileThePartsStand(@TempDir Path directory) {
        TestMultiblock machine = machine(directory);
        MultimeshRenderer renderer =
                new MultimeshRenderer(machine, new Client(machine.getPos(), "multimesh/lamp", lamp()));
        // the number of faces says the state shown: 1 active, 2 paused, 3 idle
        show(machine, MultimeshState.ACTIVE, false, 1);
        assertEquals("1 at 1.0", drawn(renderer));
        show(machine, MultimeshState.ACTIVE, true, 2);
        assertEquals("2 at 1.0", drawn(renderer), "switched off while running");
        show(machine, MultimeshState.ACTIVE, false, 3);
        assertEquals("1 at 1.0", drawn(renderer), "resumed");

        show(machine, MultimeshState.PAUSED, false, 4);
        assertEquals("2 at 0.5", drawn(renderer), "starved");
        show(machine, MultimeshState.PAUSED, true, 5);
        assertEquals("2 at 0.5", drawn(renderer), "switched off while starved");

        show(machine, MultimeshState.IDLE, false, 6);
        assertEquals("3 at 0.0", drawn(renderer));
        show(machine, MultimeshState.IDLE, true, 7);
        assertEquals("3 at 0.0", drawn(renderer), "switched off without work");
    }

    /** A part with one face that always shows and, beside it, as many as the state's number. */
    private static MultimeshFile movingLamp() {
        StringBuilder groups = new StringBuilder("{\"faces\":{\"m\":" + QUAD + "}}");
        String[] states = {"active", "paused", "paused", "idle", "idle", "idle"};
        for (String state : states) {
            groups.append(",{\"when\":{\"state\":[\"" + state + "\"]},\"faces\":{\"m\":" + QUAD + "}}");
        }
        String text = "{\"format\":\"orthrus:multimesh/1\",\"front\":\"north\","
                + "\"names\":{\"values\":[],\"places\":[],\"classes\":[],\"tanks\":[],\"points\":[]},"
                + "\"materials\":{\"m\":{\"sprite\":\"gregtech:blocks/own\",\"role\":\"plain\"}},"
                + "\"pieces\":{\"p\":{\"cells\":{\"own\":[[0,0,0]]},\"body\":[],"
                + "\"moving\":[{\"name\":\"a\",\"light\":[0,1,0],\"motion\":{\"kind\":\"slide\","
                + "\"amount\":[1024,0,0],\"driver\":{\"kind\":\"pose\",\"at\":{\"idle\":0,"
                + "\"active\":1024,\"paused\":512},\"travel\":1}},\"groups\":["
                + groups + "]}],\"points\":[]}},\"sizes\":[{\"count\":[1,1],\"pieces\":[\"p\"]}]}";
        return MultimeshReader.parse(text.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void facesOfAMovingPartFollowTheShownState(@TempDir Path directory) {
        TestMultiblock machine = machine(directory);
        MultimeshRenderer renderer =
                new MultimeshRenderer(machine, new Client(machine.getPos(), "multimesh/moving_lamp", movingLamp()));
        // beside the face that always shows: 1 active, 2 paused, 3 idle
        show(machine, MultimeshState.ACTIVE, false, 1);
        assertEquals("1 at 1.0", drawn(renderer));
        show(machine, MultimeshState.ACTIVE, true, 2);
        assertEquals("2 at 1.0", drawn(renderer), "switched off while running");
        show(machine, MultimeshState.IDLE, false, 3);
        assertEquals("3 at 0.0", drawn(renderer));
    }

    @Test
    void anUnsentNameIsReportedOnlyOnceTheValuesAreTold(@TempDir Path directory) {
        TestMultiblock machine = machine(directory);
        String name = "multimesh/unsent";
        String report = "gregtech:" + name + " tank in";
        MultimeshRenderer renderer =
                new MultimeshRenderer(machine, new Client(machine.getPos(), name, MultimeshFluidTest.model()));

        for (int i = 0; i < 100; i++) renderer.tick();
        assertFalse(MultimeshRenderer.UNSENT.contains(report), "nothing told yet");

        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        buf.writeVarInt(0);
        machine.receiveCustomData(GregtechDataCodes.MULTIMESH_VALUES, buf);
        for (int i = 0; i < 39; i++) renderer.tick();
        assertFalse(MultimeshRenderer.UNSENT.contains(report), "not yet");
        renderer.tick();
        assertTrue(MultimeshRenderer.UNSENT.contains(report), "a tank that the machine does not give");
    }
}
