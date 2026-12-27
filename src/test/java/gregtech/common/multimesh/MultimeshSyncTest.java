package gregtech.common.multimesh;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.GameStateExtension;
import gregtech.api.metatileentity.multiblock.MultimeshUse;
import gregtech.api.metatileentity.multiblock.StructureRegister;
import gregtech.api.util.world.DummySaveHandler;
import gregtech.api.util.world.DummyWorld;
import gregtech.api.util.world.LoadedWorld;
import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.storage.MapStorage;
import net.minecraftforge.event.world.WorldEvent;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

/** Which worlds are listened to, and which players and cubes a feed hears of. */
@ExtendWith(GameStateExtension.class)
class MultimeshSyncTest {

    @TempDir
    Path directory;

    @AfterEach
    void forgetCubes() {
        LoadedWorld.setCubes(null);
    }

    @Test
    void anUnloadedWorldIsListenedToNoLonger() throws ReflectiveOperationException {
        MapStorage storage = storage();
        // as the worlds of a server, those of a dimension that loads again find the same register
        for (int i = 0; i < 5; i++) {
            World world = world(storage);
            MultimeshSync.Listening listening = MultimeshSync.listening(world);
            assertNotNull(listening);
            assertSame(listening, MultimeshSync.listening(world));
            assertEquals(List.of(listening.feed()), listeners(listening.register()));

            MultimeshSync.onWorldUnload(new WorldEvent.Unload(world));
            assertEquals(List.of(), listeners(listening.register()));
        }
    }

    @Test
    void nobodyIsToldOfAWorldWithoutModels() throws ReflectiveOperationException {
        World world = world(storage());
        try {
            MultimeshUse.setOnServer(false);
            assertNull(MultimeshSync.listening(world));
            assertEquals(List.of(), listeners(StructureRegister.get(world)));
        } finally {
            MultimeshUse.setOnServer(true);
        }
    }

    @Test
    void aSentColumnBringsItsCubesOnlyInAWorldOfColumns() {
        World world = world(storage());
        List<BlockPos> column = MultimeshSync.column(world, 3, -2);
        assertEquals(16, column.size());
        for (int y = 0; y < 16; y++) {
            assertEquals(new BlockPos(3, y, -2), column.get(y));
        }

        LoadedWorld.setCubes(cubic());
        assertEquals(List.of(), MultimeshSync.column(world, 3, -2));
    }

    @Test
    void theWatchersAreThoseOfAnyOfTheCubes() {
        Map<String, Set<BlockPos>> corners = Map.of(
                "low", Set.of(new BlockPos(0, 64, 0)),
                "high", Set.of(new BlockPos(0, 80, 0)),
                "both", Set.of(new BlockPos(0, 64, 0), new BlockPos(0, 80, 0)),
                "away", Set.of(new BlockPos(640, 64, 0)));
        assertEquals(
                List.of("low", "high", "both"),
                MultimeshSync.watching(
                        List.of("low", "high", "both", "away"),
                        Set.of(new BlockPos(0, 4, 0), new BlockPos(0, 5, 0)),
                        (player, corner) -> corners.get(player).contains(corner)));
    }

    @Test
    void aPlayerWhoHasLeftOrGoneElsewhereIsNotSent() {
        World world = world(storage());
        assertTrue(MultimeshSync.reaches(false, world, world));
        assertFalse(MultimeshSync.reaches(true, world, world));
        assertFalse(MultimeshSync.reaches(false, world(storage()), world));
    }

    @Test
    void moreChangesThanAPacketTakesAreSentInSeveral() {
        List<Integer> changes = new ArrayList<>(List.of(1, 2, 3, 4, 5));
        assertEquals(List.of(List.of(1, 2), List.of(3, 4), List.of(5)), MultimeshSync.packets(changes, 2));
        assertEquals(List.of(changes), MultimeshSync.packets(changes, 5));
    }

    private MapStorage storage() {
        return new MapStorage(new DummySaveHandler() {

            @Override
            public File getMapFileFromName(@NotNull String name) {
                return directory.resolve(name + ".dat").toFile();
            }
        });
    }

    private static World world(MapStorage storage) {
        return new DummyWorld() {

            {
                mapStorage = storage;
            }
        };
    }

    private static List<?> listeners(StructureRegister register) throws ReflectiveOperationException {
        Field field = StructureRegister.class.getDeclaredField("listeners");
        field.setAccessible(true);
        return List.copyOf((List<?>) field.get(register));
    }

    private static LoadedWorld.Cubes cubic() {
        return new LoadedWorld.Cubes() {

            @Override
            public boolean isCubic(@NotNull World world) {
                return true;
            }

            @Override
            public boolean loadSaved(@NotNull World world, @NotNull BlockPos pos) {
                return false;
            }

            @Override
            public boolean make(@NotNull World world, @NotNull BlockPos pos) {
                return false;
            }

            @Override
            public boolean isWatched(@NotNull World world, @NotNull BlockPos pos) {
                return false;
            }

            @Override
            public boolean isWatchedBy(@NotNull EntityPlayerMP player, @NotNull BlockPos pos) {
                return false;
            }

            @Override
            public int minHeight(@NotNull World world) {
                return 0;
            }

            @Override
            public int maxHeight(@NotNull World world) {
                return 256;
            }
        };
    }
}
