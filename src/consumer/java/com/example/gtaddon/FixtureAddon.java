package com.example.gtaddon;

import gregtech.api.GregTechAPI;
import gregtech.api.metatileentity.registry.MTEManager;
import gregtech.api.unification.material.event.MaterialEvent;
import gregtech.api.unification.material.event.MaterialRegistryEvent;

import net.minecraft.block.Block;
import net.minecraft.item.Item;
import net.minecraft.item.crafting.IRecipe;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * A small addon written the way addons use the API. The build compiles it against the published artifact and its
 * published dependencies only, and packs it into a jar of its own, which the item drawing test runs beside ours. It is
 * never part of ours.
 */
@Mod(modid = FixtureAddon.MODID, name = "GT Consumer Fixture", version = "1.0",
     dependencies = "required-after:gregtech")
@Mod.EventBusSubscriber(modid = FixtureAddon.MODID)
public final class FixtureAddon {

    public static final String MODID = "gtaddon";

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        FixtureItems.register();
        FixtureTools.register();
        // before the block registry event: a registry gets its machine block only if it has a machine by then
        ResourceLocation machine = new ResourceLocation(MODID, "fixture_machine");
        GregTechAPI.mteManager.getRegistry(MODID).register(1, machine, new FixtureMachine(machine));
        FixtureDrawing.registerMachines();
        if (event.getSide().isClient()) {
            FixtureTimePipeRenderer.INSTANCE.preInit();
            FixtureTagPipeRenderer.INSTANCE.preInit();
            FixtureGlowPipeRenderer.INSTANCE.preInit();
            FixtureBrokenPipeRenderer.INSTANCE.preInit();
        }
    }

    @SubscribeEvent
    public static void registerMaterialRegistry(MaterialRegistryEvent event) {
        GregTechAPI.materialManager.createRegistry(MODID);
    }

    @SubscribeEvent
    public static void registerMaterials(MaterialEvent event) {
        FixtureMaterials.register();
    }

    @SubscribeEvent
    public static void registerMachineRegistry(MTEManager.MTERegistryEvent event) {
        GregTechAPI.mteManager.createRegistry(MODID);
    }

    @SubscribeEvent
    public static void registerBlocks(RegistryEvent.Register<Block> event) {
        FixtureDrawing.registerBlocks(event.getRegistry());
    }

    @SubscribeEvent
    public static void registerItems(RegistryEvent.Register<Item> event) {
        event.getRegistry().register(FixtureItems.items);
        event.getRegistry().register(FixtureTools.probe.get());
        FixtureDrawing.registerItems(event.getRegistry());
    }

    @SubscribeEvent
    public static void registerRecipes(RegistryEvent.Register<IRecipe> event) {
        FixtureRecipes.register();
    }
}
