package com.example.gtaddon;

import com.example.gtaddon.multimesh.FixtureDrumMachine;
import com.example.gtaddon.multimesh.FixtureMoversMachine;
import com.example.gtaddon.multimesh.FixtureTanksMachine;
import com.example.gtaddon.multimesh.FixtureWorksMachine;
import gregtech.client.renderer.look.MultimeshCells;
import gregtech.client.renderer.look.MultimeshHold;
import gregtech.client.renderer.look.Multimeshes;

import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.client.event.ModelRegistryEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;

import org.apache.logging.log4j.LogManager;

import java.util.Map;

/**
 * Declares the model of {@link FixtureDrumMachine}, and draws machines from models without a machine there. The property
 * {@code gtaddon.multimeshes} names further models to load, separated by commas. With it the client listens to chat
 * for
 *
 * <pre>
 * gtmultimesh put id x y z front upwards flipped model count
 * gtmultimesh remove id
 * </pre>
 *
 * with the controller's position and the model as {@code modid:name}, and logs what it did. Models are off by default:
 * the client loads them only with {@code enableThreeDimensionalMachines} on, and the fixture's own machines use them only
 * with {@code enableMultiblockModels} on.
 */
@Mod.EventBusSubscriber(modid = FixtureAddon.MODID, value = Side.CLIENT)
public final class FixtureMultimeshes {

    private static final String MODELS = System.getProperty("gtaddon.multimeshes", "");
    private static final String COMMAND = "gtmultimesh ";

    private FixtureMultimeshes() {}

    @SubscribeEvent
    public static void declareModels(ModelRegistryEvent event) {
        Multimeshes.declare(FixtureDrumMachine.MODEL);
        Multimeshes.declare(FixtureMoversMachine.MODEL);
        Multimeshes.declare(FixtureTanksMachine.MODEL);
        Multimeshes.declare(FixtureWorksMachine.MODEL);
        if (MODELS.isEmpty()) return;
        for (String model : MODELS.split(",")) {
            Multimeshes.declare(new ResourceLocation(model));
        }
    }

    @SubscribeEvent
    public static void onChat(ClientChatReceivedEvent event) {
        if (MODELS.isEmpty()) return;
        String text = event.getMessage().getUnformattedText();
        int start = text.indexOf(COMMAND);
        if (start < 0) return;
        String command = text.substring(start + COMMAND.length()).trim();
        String done;
        try {
            run(command.split(" +"));
            done = "done";
        } catch (RuntimeException e) {
            done = "refused, " + e;
        }
        LogManager.getLogger(FixtureAddon.MODID).info("multimesh {}: {}", command, done);
    }

    private static void run(String[] words) {
        long id = Long.parseLong(words[1]);
        switch (words[0]) {
            case "put" -> MultimeshCells.put(id, new MultimeshHold(
                    new BlockPos(Integer.parseInt(words[2]), Integer.parseInt(words[3]), Integer.parseInt(words[4])),
                    EnumFacing.valueOf(words[5]),
                    EnumFacing.valueOf(words[6]),
                    Boolean.parseBoolean(words[7]),
                    new ResourceLocation(words[8]),
                    Integer.parseInt(words[9]),
                    Map.of()));
            case "remove" -> MultimeshCells.remove(id);
            default -> throw new IllegalArgumentException("no command " + words[0]);
        }
    }
}
