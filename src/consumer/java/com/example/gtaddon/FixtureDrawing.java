package com.example.gtaddon;

import com.example.gtaddon.multimesh.FixtureDrumMachine;
import com.example.gtaddon.multimesh.FixtureMoversMachine;
import com.example.gtaddon.multimesh.FixtureTanksMachine;
import com.example.gtaddon.multimesh.FixtureWorksMachine;

import gregtech.api.unification.material.registry.MaterialRegistry;
import gregtech.common.pipelike.fluidpipe.BlockFluidPipe;
import gregtech.common.pipelike.fluidpipe.FluidPipeType;
import gregtech.api.GregTechAPI;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.registry.MTERegistry;
import gregtech.api.pipenet.block.material.BlockMaterialPipe;
import gregtech.api.unification.material.properties.FluidPipeProperties;
import gregtech.common.pipelike.fluidpipe.ItemBlockFluidPipe;
import gregtech.common.pipelike.optical.ItemBlockOpticalPipe;

import net.minecraft.block.Block;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.registries.IForgeRegistry;

/** The machines, pipes and blocks whose item drawing a test records. */
public final class FixtureDrawing {

    static FixtureTimePipe timePipe;
    static FixtureTagPipe tagPipe;
    static FixtureUndescribedPipe undescribedPipe;
    static FixtureBeamPipe beamPipe, brokenPipe;
    static FixtureUnknownLookPipe unknownLookPipe;
    /**
     * Pipes with something of their own that GregTech's defaults must leave: a state mapper set as the block is
     * registered, one set in the model registry event, a blockstate file under the game's own mapper, and a colour
     * handler on a pipe drawn by the pipe model.
     */
    static BlockFluidPipe mappedPipe, bakedPipe, jsonPipe, paintedPipe;
    static Block tinted;
    /** Its item model follows its stack's tag, its item colour {@link FixtureClock#colour}, its item model throws. */
    static Block variant, liveTinted, broken;

    private FixtureDrawing() {}

    static void registerBlocks(IForgeRegistry<Block> blocks) {
        timePipe = pipe(new FixtureTimePipe(GregTechAPI.materialManager.getRegistry(FixtureAddon.MODID)),
                "time_pipe");
        tagPipe = pipe(new FixtureTagPipe(GregTechAPI.materialManager.getRegistry(FixtureAddon.MODID)), "tag_pipe");
        undescribedPipe = pipe(
                new FixtureUndescribedPipe(GregTechAPI.materialManager.getRegistry(FixtureAddon.MODID)),
                "undescribed_pipe");
        beamPipe = named(new FixtureBeamPipe(), "beam_pipe");
        brokenPipe = named(new FixtureBrokenPipe(), "broken_pipe");
        unknownLookPipe = named(new FixtureUnknownLookPipe(), "unknown_look_pipe");
        blocks.registerAll(beamPipe, brokenPipe, unknownLookPipe);
        mappedPipe = pipe(new BlockFluidPipe(FluidPipeType.NORMAL, registry()), "mapped_pipe");
        bakedPipe = pipe(new BlockFluidPipe(FluidPipeType.NORMAL, registry()), "baked_pipe");
        jsonPipe = pipe(new FixtureOwnModelPipe(registry()), "json_pipe");
        paintedPipe = pipe(new BlockFluidPipe(FluidPipeType.NORMAL, registry()), "painted_pipe");
        blocks.registerAll(mappedPipe, bakedPipe, jsonPipe, paintedPipe);
        tinted = cube("tinted");
        variant = cube("variant_block");
        liveTinted = cube("live_tinted");
        broken = cube("broken_block");
        blocks.registerAll(timePipe, tagPipe, undescribedPipe, tinted, variant, liveTinted, broken);
    }

    private static MaterialRegistry registry() {
        return GregTechAPI.materialManager.getRegistry(FixtureAddon.MODID);
    }

    private static Block cube(String name) {
        return named(new FixtureTintedBlock(), name);
    }

    private static <T extends Block> T named(T block, String name) {
        block.setRegistryName(FixtureAddon.MODID, name);
        block.setTranslationKey("gtaddon." + name);
        return block;
    }

    private static <T extends BlockMaterialPipe<?, FluidPipeProperties>> T pipe(T pipe, String name) {
        pipe.setRegistryName(FixtureAddon.MODID, name);
        pipe.setTranslationKey("gtaddon." + name);
        pipe.addPipeMaterial(FixtureMaterials.fixtureAlloy,
                new FluidPipeProperties(1000, 100, true, false, false, false));
        return pipe;
    }

    static void registerItems(IForgeRegistry<Item> items) {
        items.register(new ItemBlockFluidPipe(timePipe).setRegistryName(timePipe.getRegistryName()));
        items.register(new ItemBlockFluidPipe(tagPipe).setRegistryName(tagPipe.getRegistryName()));
        items.register(
                new ItemBlockFluidPipe(undescribedPipe).setRegistryName(undescribedPipe.getRegistryName()));
        for (FixtureBeamPipe pipe : new FixtureBeamPipe[] {beamPipe, brokenPipe}) {
            items.register(new ItemBlockOpticalPipe(pipe).setRegistryName(pipe.getRegistryName()));
        }
        for (Block block : new Block[] {tinted, variant, liveTinted, broken}) {
            items.register(new ItemBlock(block).setRegistryName(block.getRegistryName()));
        }
    }

    static void registerMachines() {
        MTERegistry machines = GregTechAPI.mteManager.getRegistry(FixtureAddon.MODID);
        machine(machines, 2, "animated", FixtureAnimatedMachine::new);
        machine(machines, 3, "clock_look", FixtureClockLookMachine::new);
        machine(machines, 4, "helper_generator", FixtureHelperGenerator::new);
        machine(machines, 5, "throwing", FixtureThrowingMachine::new);
        machine(machines, 6, "count", FixtureCountMachine::new);
        machine(machines, 7, "drum", FixtureDrumMachine::new);
        machine(machines, 8, "movers", FixtureMoversMachine::new);
        machine(machines, 9, "works", FixtureWorksMachine::new);
        machine(machines, 10, "tanks", FixtureTanksMachine::new);
    }

    private static void machine(MTERegistry registry, int id, String name,
                                java.util.function.Function<ResourceLocation, MetaTileEntity> machine) {
        ResourceLocation key = new ResourceLocation(FixtureAddon.MODID, name);
        registry.register(id, key, machine.apply(key));
    }
}
