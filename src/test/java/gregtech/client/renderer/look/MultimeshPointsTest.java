package gregtech.client.renderer.look;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.Bootstrap;
import gregtech.GameStateExtension;
import gregtech.api.metatileentity.multiblock.StructureTestWorld;
import gregtech.api.metatileentity.multiblock.TestMultiblock;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import net.minecraft.init.Blocks;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

/** Where a machine's points are, and in what order. */
@ExtendWith(GameStateExtension.class)
class MultimeshPointsTest {

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
        TestMeshes.turnOn();
    }

    @Test
    void thePointsComeInTheOrderOfThePiecesThenTheCopiesThenTheList() {
        MultimeshFile model = MultimeshReader.parse(MultimeshSamples.bytes("accepted/chimney.json"));
        MultimeshTurn turn = MultimeshTurn.of(EnumFacing.NORTH, EnumFacing.NORTH, false);
        MultimeshRenderer.PointAt[] points = MultimeshRenderer.points(model.at(2), turn, BlockPos.ORIGIN);
        assertEquals(
                List.of("smoke", "smoke", "steam", "smoke", "steam"),
                Arrays.stream(points).map(MultimeshRenderer.PointAt::name).toList());
        // the bay's smoke, and the same one bay further on
        assertEquals(points[1].place().x + 1, points[3].place().x, 1e-9);
        assertEquals(points[2].place().x + 1, points[4].place().x, 1e-9);
        assertEquals(1, points[2].direction().length(), 1e-9);
    }

    @Test
    void pointsAreTickedOnlyWhileTheStructureIsFormed(@TempDir Path directory) {
        StructureTestWorld world = new StructureTestWorld(directory);
        BlockPos at = new BlockPos(5, 64, 5);
        TestMultiblock machine =
                TestMultiblock.place(world, at, EnumFacing.NORTH, 1, new String[] {"X"}, new String[] {"S"});
        world.put(at.south(), Blocks.IRON_BLOCK.getDefaultState());
        MultimeshRenderer.PointAt[] points = {
            new MultimeshRenderer.PointAt("a", new Vec3d(1, 2, 3), new Vec3d(0, 1, 0)),
            new MultimeshRenderer.PointAt("b", new Vec3d(4, 5, 6), new Vec3d(1, 0, 0))
        };
        MultimeshRenderer.tickPoints(machine, points);
        assertEquals(List.of(), machine.ticked, "unformed");

        machine.checkStructurePattern();
        assertTrue(machine.isStructureFormed());
        MultimeshRenderer.tickPoints(machine, points);
        assertEquals(List.of("a (1.0, 2.0, 3.0) (0.0, 1.0, 0.0)", "b (4.0, 5.0, 6.0) (1.0, 0.0, 0.0)"), machine.ticked);
    }
}
