package gregtech.api.metatileentity.multiblock;

import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntityHolder;
import gregtech.api.metatileentity.interfaces.IGregTechTileEntity;
import gregtech.api.pattern.BlockPattern;
import gregtech.api.pattern.FactoryBlockPattern;
import gregtech.api.pattern.PatternMatchContext;
import gregtech.api.util.GTUtility;
import gregtech.client.renderer.ICubeRenderer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.init.Blocks;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraftforge.fluids.FluidStack;
import org.jetbrains.annotations.NotNull;

/** A machine of the pattern a test gives it, whose model and places the test sets. */
public final class TestMultiblock extends MultiblockControllerBase {

    private Function<TestMultiblock, BlockPattern> pattern;
    public boolean modelled;
    boolean flips;
    /** What a machine without a recipe logic shows. */
    boolean running, suspended;
    /** As a machine that invalidates itself while it forms. */
    boolean refusesInForm;
    /** As a machine with a condition of its own that does not hold. */
    boolean refused;

    final Map<String, String> fitted = new HashMap<>();
    /** What the tanks hold, and how often it was asked. */
    final Map<String, FluidStack> tanks = new HashMap<>();

    int asked;
    /** The tick the machine counts itself to be at, where a test gives it one. */
    long tick = -1;
    /** The points ticked, each as its name, place and direction. */
    public final List<String> ticked = new ArrayList<>();

    private TestMultiblock(String name) {
        super(GTUtility.gregtechId(name));
    }

    /**
     * Stands a machine in a world: the aisles are given back to front, the controller in the last, {@code S} is the controller, {@code X} is iron,
     * {@code Y} is gold and a space is anything. The first aisle repeats as often as {@code longest} says.
     */
    public static TestMultiblock place(
            StructureTestWorld world, BlockPos pos, EnumFacing front, int longest, String[]... aisles) {
        return place("structure_test", world, pos, front, longest, aisles);
    }

    public static TestMultiblock place(
            String name, StructureTestWorld world, BlockPos pos, EnumFacing front, int longest, String[]... aisles) {
        TestMultiblock machine = new TestMultiblock(name);
        machine.pattern = self -> {
            FactoryBlockPattern factory = FactoryBlockPattern.start();
            for (int i = 0; i < aisles.length; i++) {
                factory.aisle(aisles[i]);
                if (i == 0 && longest > 1) factory.setRepeatable(1, longest);
            }
            return factory.where('S', self.selfPredicate())
                    .where('X', states(Blocks.IRON_BLOCK.getDefaultState()))
                    .where('Y', states(Blocks.GOLD_BLOCK.getDefaultState()))
                    .where(' ', any())
                    .where('#', air())
                    .build();
        };
        machine.setFrontFacing(front);
        MetaTileEntityHolder holder = new MetaTileEntityHolder() {

            {
                setRawMetaTileEntity(machine);
            }
        };
        world.put(pos, Blocks.CHEST.getDefaultState());
        world.setTileEntity(pos, holder);
        machine.reinitializeStructurePattern();
        return machine;
    }

    static TestMultiblock of(StructureTestWorld world, BlockPos pos) {
        return (TestMultiblock) ((IGregTechTileEntity) world.tiles.get(pos)).getMetaTileEntity();
    }

    @Override
    public long getOffsetTimer() {
        return tick < 0 ? super.getOffsetTimer() : tick;
    }

    @Override
    protected BlockPattern createStructurePattern() {
        return this.pattern == null ? null : this.pattern.apply(this);
    }

    @Override
    public ResourceLocation getMultimesh() {
        return this.modelled ? GTUtility.gregtechId("multimesh/test") : null;
    }

    @Override
    public @NotNull MultimeshStatus getMultimeshStatus() {
        return multimeshRunning(running, suspended);
    }

    @Override
    public @NotNull Map<String, String> getMultimeshFitted() {
        return this.fitted;
    }

    @Override
    public @NotNull Map<String, FluidStack> getMultimeshFluids() {
        asked++;
        return tanks;
    }

    @Override
    public void tickMultimeshPoint(@NotNull String name, @NotNull Vec3d place, @NotNull Vec3d direction) {
        ticked.add(name + " " + place + " " + direction);
    }

    @Override
    public boolean allowsFlip() {
        return this.flips;
    }

    @Override
    protected boolean mayBeFormed(PatternMatchContext context) {
        return !refused;
    }

    @Override
    protected void formStructure(PatternMatchContext context) {
        if (refusesInForm) invalidateStructure();
    }

    @Override
    protected void updateFormedValid() {}

    @Override
    public ICubeRenderer getBaseTexture(IMultiblockPart sourcePart) {
        return null;
    }

    @Override
    public MetaTileEntity createMetaTileEntity(IGregTechTileEntity tileEntity) {
        return new TestMultiblock(metaTileEntityId.getPath());
    }
}
