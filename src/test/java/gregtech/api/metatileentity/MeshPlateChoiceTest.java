package gregtech.api.metatileentity;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.api.GTValues;
import gregtech.api.cover.Cover;
import gregtech.api.look.MachineLook;
import gregtech.api.look.MachineMeshes;
import gregtech.api.pipenet.tile.TileEntityPipeBase;
import gregtech.api.util.GTUtility;
import gregtech.api.util.world.DummyWorld;
import gregtech.client.renderer.look.MeshLook;
import gregtech.client.renderer.look.Meshes;
import gregtech.client.renderer.look.TestMeshes;
import gregtech.common.ConfigHolder;
import gregtech.common.metatileentities.MetaTileEntities;
import gregtech.common.metatileentities.electric.SimpleMachineMetaTileEntityResizable;
import gregtech.common.pipelike.cable.tile.TileEntityCable;
import gregtech.common.pipelike.fluidpipe.tile.TileEntityFluidPipe;
import gregtech.common.pipelike.itempipe.tile.TileEntityItemPipe;
import io.netty.buffer.Unpooled;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.network.PacketBuffer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Which sides of a mesh machine draw the plate: those a cover, an output, a cable or a pipe takes, or a block hides. */
class MeshPlateChoiceTest {

    private static final List<Supplier<TileEntityPipeBase<?, ?>>> PIPES =
            List.of(TileEntityCable::new, TileEntityItemPipe::new, TileEntityFluidPipe::new);

    @BeforeAll
    static void bootstrap() {
        TestMeshes.turnOn();
        AutoOutputTestMachine.bootstrap();
        MachineMeshes.provide(MeshLook::add);
        Meshes.load(TestMeshes.classpath());
        TestMeshes.bake();
    }

    @AfterAll
    static void withdraw() {
        TestMeshes.unbake();
        MachineMeshes.provide((look, mesh, front, active, working, frontCovered, topCovered) -> false);
    }

    private static AutoOutputTestMachine machine() {
        AutoOutputTestMachine machine = new AutoOutputTestMachine();
        machine.setMesh("macerator");
        return machine;
    }

    /** The mesh parts the machine draws with a tile beside one of its sides. */
    private static List<String> parts(AutoOutputTestMachine machine, EnumFacing side, TileEntity beside) {
        return parts(machine, side, beside, Blocks.AIR.getDefaultState());
    }

    /** The mesh parts the machine draws with a tile and a block beside one of its sides. */
    private static List<String> parts(
            AutoOutputTestMachine machine, EnumFacing side, TileEntity beside, IBlockState block) {
        BlockPos at = BlockPos.ORIGIN.offset(side);
        IBlockAccess world = (IBlockAccess) Proxy.newProxyInstance(
                IBlockAccess.class.getClassLoader(), new Class<?>[] {IBlockAccess.class}, (self, method, args) -> {
                    if (method.getReturnType() != IBlockState.class) return at.equals(args[0]) ? beside : null;
                    // the machine's own place holds a full cube, as the machine block is
                    if (BlockPos.ORIGIN.equals(args[0])) return Blocks.STONE.getDefaultState();
                    return at.equals(args[0]) ? block : Blocks.AIR.getDefaultState();
                });
        MachineLook.Builder builder = new MachineLook.Builder().at(world, BlockPos.ORIGIN);
        machine.describeLook(builder);
        List<String> drawn = builder.build(machine, false, 0x3F, 0).entries().stream()
                .map(entry -> entry.key().key().toString())
                .toList();
        return List.of("front_open", "front_plate", "top_open", "top_plate").stream()
                .filter(part ->
                        drawn.contains(MeshLook.key("macerator", part).key().toString()))
                .toList();
    }

    private static TileEntityPipeBase<?, ?> pipe(Supplier<TileEntityPipeBase<?, ?>> type, EnumFacing connected) {
        TileEntityPipeBase<?, ?> pipe = type.get();
        pipe.setWorld(DummyWorld.INSTANCE);
        pipe.setPos(BlockPos.ORIGIN.offset(connected.getOpposite()));
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        buf.writeVarInt(1 << connected.getIndex());
        pipe.receiveCustomData(gregtech.api.capability.GregtechDataCodes.UPDATE_CONNECTIONS, buf);
        return pipe;
    }

    @Test
    void aMachineMadeFromAMeshedOneDrawsTheMesh() {
        SimpleMachineMetaTileEntity resizable = new SimpleMachineMetaTileEntityResizable(
                GTUtility.gregtechId("mesh_resizable_test"), AutoOutputTestMachine.map(), -1, -1, null, 1);
        resizable.setMesh("macerator");
        for (SimpleMachineMetaTileEntity sample : List.of(machine(), resizable)) {
            MetaTileEntity made = sample.createMetaTileEntity(null);
            AutoOutputTestMachine.attach(made);
            MachineLook.Builder builder = new MachineLook.Builder();
            made.describeLook(builder);
            List<String> drawn = builder.build(made, false, 0x3F, 0).entries().stream()
                    .map(entry -> entry.key().key())
                    .toList();
            for (String part : MeshLook.parts(false, false)) {
                assertTrue(drawn.contains(MeshLook.key("macerator", part).key()), made.getClass() + " " + drawn);
            }
        }
    }

    @Test
    void theRegisteredLvMaceratorDrawsItsMesh() {
        MetaTileEntity made = MetaTileEntities.MACERATOR[GTValues.LV].createMetaTileEntity(null);
        AutoOutputTestMachine.attach(made);
        MachineLook.Builder builder = new MachineLook.Builder();
        made.describeLook(builder);
        List<String> drawn = builder.build(made, false, 0x3F, 0).entries().stream()
                .map(entry -> entry.key().key())
                .toList();
        for (String part : MeshLook.parts(false, false)) {
            assertTrue(drawn.contains(MeshLook.key("macerator", part).key()), drawn.toString());
        }
    }

    @Test
    void eachRegisteredMaceratorDrawsTheMeshOfItsTier() {
        for (int tier = GTValues.LV; tier <= GTValues.UV; tier++) {
            String name = MachineMeshes.tierName("macerator", tier);
            MetaTileEntity made = MetaTileEntities.MACERATOR[tier].createMetaTileEntity(null);
            AutoOutputTestMachine.attach(made);
            MachineLook.Builder builder = new MachineLook.Builder();
            made.describeLook(builder);
            List<String> drawn = builder.build(made, false, 0x3F, 0).entries().stream()
                    .map(entry -> entry.key().key())
                    .toList();
            for (String part : MeshLook.parts(false, false)) {
                assertTrue(drawn.contains(MeshLook.key(name, part).key()), name + " " + drawn);
            }
        }
    }

    @Test
    void turningThreeDimensionalMachinesOffDrawsTheCubeLookFromTheNextReload() {
        List<MachineLook.Entry> cube = entries(new AutoOutputTestMachine());
        List<MachineLook.Entry> meshed = entries(machine());
        assertNotEquals(cube, meshed);
        try {
            ConfigHolder.client.enableThreeDimensionalMachines = false;
            assertEquals(meshed, entries(machine()), "no reload yet");
            reload();
            assertEquals(cube, entries(machine()));
            assertTrue(Meshes.sprites().isEmpty());
            ConfigHolder.client.enableThreeDimensionalMachines = true;
            assertEquals(cube, entries(machine()), "no reload yet");
            reload();
            assertEquals(meshed, entries(machine()));
        } finally {
            ConfigHolder.client.enableThreeDimensionalMachines = true;
            reload();
        }
    }

    private static void reload() {
        Meshes.load(TestMeshes.classpath());
        TestMeshes.bake();
    }

    /** What a machine draws with no world. */
    private static List<MachineLook.Entry> entries(AutoOutputTestMachine machine) {
        AutoOutputTestMachine.attach(machine);
        MachineLook.Builder builder = new MachineLook.Builder();
        machine.describeLook(builder);
        return builder.build(machine, false, 0x3F, 0).entries();
    }

    @Test
    void anOpeningWithNothingThereStaysOpen() {
        assertEquals(List.of("front_open", "top_open"), parts(machine(), EnumFacing.UP, null));
    }

    @Test
    void aConnectedCableOrPipePlatesTheOpeningItMeets() {
        for (Supplier<TileEntityPipeBase<?, ?>> type : PIPES) {
            assertEquals(
                    List.of("front_open", "top_plate"), parts(machine(), EnumFacing.UP, pipe(type, EnumFacing.DOWN)));
            assertEquals(
                    List.of("front_plate", "top_open"),
                    parts(machine(), EnumFacing.NORTH, pipe(type, EnumFacing.SOUTH)));
        }
    }

    @Test
    void aPipeThatDoesNotConnectLeavesTheOpening() {
        for (Supplier<TileEntityPipeBase<?, ?>> type : PIPES) {
            assertEquals(
                    List.of("front_open", "top_open"), parts(machine(), EnumFacing.UP, pipe(type, EnumFacing.NORTH)));
        }
    }

    @Test
    void anOutputPlatesTheOpeningItSitsOn() {
        AutoOutputTestMachine machine = machine();
        machine.setOutputFacingItems(EnumFacing.UP);
        assertEquals(List.of("front_open", "top_plate"), parts(machine, EnumFacing.UP, null));
    }

    @Test
    void aSolidBlockThatHidesAnOpeningPlatesIt() {
        IBlockState stone = Blocks.STONE.getDefaultState();
        assertEquals(List.of("front_open", "top_plate"), parts(machine(), EnumFacing.UP, null, stone));
        assertEquals(List.of("front_plate", "top_open"), parts(machine(), EnumFacing.NORTH, null, stone));
    }

    @Test
    void aBlockThatCanBeSeenPastLeavesTheOpening() {
        IBlockState slab = Blocks.STONE_SLAB.getDefaultState();
        for (IBlockState block : List.of(Blocks.GLASS.getDefaultState(), slab, Blocks.AIR.getDefaultState())) {
            for (EnumFacing side : List.of(EnumFacing.UP, EnumFacing.NORTH)) {
                assertEquals(
                        List.of("front_open", "top_open"), parts(machine(), side, null, block), block + " " + side);
            }
        }
    }

    @Test
    void aCoverPlatesTheOpeningItSitsOn() throws ReflectiveOperationException {
        AutoOutputTestMachine machine = machine();
        Field covers = MetaTileEntity.class.getDeclaredField("covers");
        covers.setAccessible(true);
        // the game adds a cover only to a machine in a world
        @SuppressWarnings("unchecked")
        Map<EnumFacing, Cover> map = (Map<EnumFacing, Cover>) covers.get(machine);
        map.put(EnumFacing.UP, (Cover) Proxy.newProxyInstance(
                Cover.class.getClassLoader(), new Class<?>[] {Cover.class}, (self, method, args) -> null));
        assertEquals(List.of("front_open", "top_plate"), parts(machine, EnumFacing.UP, null));
    }
}
