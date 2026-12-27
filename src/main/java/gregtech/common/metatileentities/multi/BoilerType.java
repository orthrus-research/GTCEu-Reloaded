package gregtech.common.metatileentities.multi;

import static gregtech.common.blocks.BlockBoilerCasing.BoilerCasingType.*;
import static gregtech.common.blocks.BlockFireboxCasing.FireboxCasingType.*;
import static gregtech.common.blocks.BlockMetalCasing.MetalCasingType.*;
import static gregtech.common.blocks.MetaBlocks.*;

import gregtech.api.look.LookKey;
import gregtech.api.look.Looks;
import net.minecraft.block.state.IBlockState;

public enum BoilerType {
    BRONZE(
            800,
            1200,
            METAL_CASING.getState(BRONZE_BRICKS),
            BOILER_FIREBOX_CASING.getState(BRONZE_FIREBOX),
            BOILER_CASING.getState(BRONZE_PIPE),
            Looks.BRONZE_PLATED_BRICKS,
            Looks.BRONZE_FIREBOX,
            Looks.BRONZE_FIREBOX_ACTIVE,
            Looks.LARGE_BRONZE_BOILER),

    STEEL(
            1800,
            1800,
            METAL_CASING.getState(STEEL_SOLID),
            BOILER_FIREBOX_CASING.getState(STEEL_FIREBOX),
            BOILER_CASING.getState(STEEL_PIPE),
            Looks.SOLID_STEEL_CASING,
            Looks.STEEL_FIREBOX,
            Looks.STEEL_FIREBOX_ACTIVE,
            Looks.LARGE_STEEL_BOILER),

    TITANIUM(
            3200,
            2400,
            METAL_CASING.getState(TITANIUM_STABLE),
            BOILER_FIREBOX_CASING.getState(TITANIUM_FIREBOX),
            BOILER_CASING.getState(TITANIUM_PIPE),
            Looks.STABLE_TITANIUM_CASING,
            Looks.TITANIUM_FIREBOX,
            Looks.TITANIUM_FIREBOX_ACTIVE,
            Looks.LARGE_TITANIUM_BOILER),

    TUNGSTENSTEEL(
            6400,
            3000,
            METAL_CASING.getState(TUNGSTENSTEEL_ROBUST),
            BOILER_FIREBOX_CASING.getState(TUNGSTENSTEEL_FIREBOX),
            BOILER_CASING.getState(TUNGSTENSTEEL_PIPE),
            Looks.ROBUST_TUNGSTENSTEEL_CASING,
            Looks.TUNGSTENSTEEL_FIREBOX,
            Looks.TUNGSTENSTEEL_FIREBOX_ACTIVE,
            Looks.LARGE_TUNGSTENSTEEL_BOILER);

    // Workable Data
    private final int steamPerTick;
    private final int ticksToBoiling;

    // Structure Data
    public final IBlockState casingState;
    public final IBlockState fireboxState;
    public final IBlockState pipeState;

    // Rendering Data
    public final LookKey casingRenderer;
    public final LookKey fireboxIdleRenderer;
    public final LookKey fireboxActiveRenderer;
    public final LookKey frontOverlay;

    BoilerType(
            int steamPerTick,
            int ticksToBoiling,
            IBlockState casingState,
            IBlockState fireboxState,
            IBlockState pipeState,
            LookKey casingRenderer,
            LookKey fireboxIdleRenderer,
            LookKey fireboxActiveRenderer,
            LookKey frontOverlay) {
        this.steamPerTick = steamPerTick;
        this.ticksToBoiling = ticksToBoiling;

        this.casingState = casingState;
        this.fireboxState = fireboxState;
        this.pipeState = pipeState;

        this.casingRenderer = casingRenderer;
        this.fireboxIdleRenderer = fireboxIdleRenderer;
        this.fireboxActiveRenderer = fireboxActiveRenderer;
        this.frontOverlay = frontOverlay;
    }

    public int steamPerTick() {
        return steamPerTick;
    }

    public int getTicksToBoiling() {
        return ticksToBoiling;
    }

    public int runtimeBoost(int ticks) {
        switch (this) {
            case BRONZE:
                return ticks * 2;
            case STEEL:
                return ticks * 150 / 100;
            case TITANIUM:
                return ticks * 120 / 100;
            case TUNGSTENSTEEL:
                return ticks;
        }
        return 0;
    }
}
