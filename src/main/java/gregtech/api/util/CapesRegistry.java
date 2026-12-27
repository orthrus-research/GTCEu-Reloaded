package gregtech.api.util;

import static gregtech.api.util.GTUtility.gregtechId;

import gregtech.api.GregTechAPI;
import gregtech.core.network.packets.PacketNotifyCapeChange;
import java.io.File;
import java.io.IOException;
import java.util.*;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementManager;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Tuple;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.Constants;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

public class CapesRegistry {

    public static final ResourceLocation ACE_CAPE_TEXTURE = gregtechId("textures/capes/acecape.png");
    public static final ResourceLocation AGENDER_CAPE_TEXTURE = gregtechId("textures/capes/agendercape.png");
    public static final ResourceLocation AROMANTIC_CAPE_TEXTURE = gregtechId("textures/capes/aromanticcape.png");
    public static final ResourceLocation BI_CAPE_TEXTURE = gregtechId("textures/capes/bicape.png");
    public static final ResourceLocation GENDERFLUID_CAPE_TEXTURE = gregtechId("textures/capes/genderfluidcape.png");
    public static final ResourceLocation GENDERQUEER_CAPE_TEXTURE = gregtechId("textures/capes/genderqueercape.png");
    public static final ResourceLocation GREEN_CAPE_TEXTURE = gregtechId("textures/capes/greencape.png");
    public static final ResourceLocation GREGTECH_CAPE_TEXTURE = gregtechId("textures/capes/gregtechcape.png");
    public static final ResourceLocation INTERSEX_CAPE_TEXTURE = gregtechId("textures/capes/intersexcape.png");
    public static final ResourceLocation LESBIAN_CAPE_TEXTURE = gregtechId("textures/capes/lesbiancape.png");
    public static final ResourceLocation NONBINARY_CAPE_TEXTURE = gregtechId("textures/capes/nonbinarycape.png");
    public static final ResourceLocation PAN_CAPE_TEXTURE = gregtechId("textures/capes/pancape.png");
    public static final ResourceLocation RAINBOW_CAPE_TEXTURE = gregtechId("textures/capes/rainbowcape.png");
    public static final ResourceLocation RED_CAPE_TEXTURE = gregtechId("textures/capes/redcape.png");
    public static final ResourceLocation TRANS_CAPE_TEXTURE = gregtechId("textures/capes/transcape.png");
    public static final ResourceLocation YELLOW_CAPE_TEXTURE = gregtechId("textures/capes/yellowcape.png");

    private static final Map<UUID, List<ResourceLocation>> UNLOCKED_CAPES = new HashMap<>();
    private static final Map<UUID, ResourceLocation> WORN_CAPES = new HashMap<>();
    private static final Map<Advancement, ResourceLocation> CAPE_ADVANCEMENTS = new HashMap<>();
    private static final Set<ResourceLocation> FREE_CAPES = new HashSet<>();

    public static void registerDevCapes() {
        unlockCape(
                UUID.fromString("a24a9108-23d2-43fc-8db7-43f809d017db"), GREGTECH_CAPE_TEXTURE); // ALongStringOfNumbers
        unlockCape(UUID.fromString("77e2129d-8f68-4025-9394-df946f1f3aee"), GREGTECH_CAPE_TEXTURE); // Brachy84
        unlockCape(UUID.fromString("c1377a67-4585-46b6-b70e-dfaa419f1e71"), GREGTECH_CAPE_TEXTURE); // BraggestSage833
        unlockCape(UUID.fromString("aaf70ec1-ac70-494f-9966-ea5933712750"), GREGTECH_CAPE_TEXTURE); // Bruberu
        unlockCape(UUID.fromString("77c0be85-2619-4ab7-96e8-627b45682e04"), GREGTECH_CAPE_TEXTURE); // Exaxxion4096
        unlockCape(UUID.fromString("88374b6a-4710-46cd-bb04-a1580905a918"), GREGTECH_CAPE_TEXTURE); // Ghzdude
        unlockCape(UUID.fromString("5d7073e3-882f-4c4a-94b3-0e5ba1c11e02"), GREGTECH_CAPE_TEXTURE); // htmlcsjs
        unlockCape(UUID.fromString("30628e4c-f7ac-427f-8ca7-aab2c0572be8"), GREGTECH_CAPE_TEXTURE); // TheLastKumquat
        unlockCape(UUID.fromString("44f38ff8-aad7-49c3-acb3-d92317af9078"), GREGTECH_CAPE_TEXTURE); // LAGIdiot
        // todo Mikerooni (when he gets a new account)
        unlockCape(UUID.fromString("4a57640e-c1b1-4413-a6ab-e9a8b60ec167"), GREGTECH_CAPE_TEXTURE); // PrototypeTrousers
        unlockCape(UUID.fromString("12892f29-9eef-47ed-b8fb-df3e0e90db0c"), GREGTECH_CAPE_TEXTURE); // Quarri6343
        unlockCape(UUID.fromString("1184eb79-5831-4f7d-b8f4-3a46fccf7a1d"), GREGTECH_CAPE_TEXTURE); // screret
        unlockCape(UUID.fromString("a82fb558-64f9-4dd6-a87d-84040e84bb43"), GREGTECH_CAPE_TEXTURE); // serenibyss
        unlockCape(UUID.fromString("fbd96f69-60f9-481c-b71e-4b190cd5fc72"), GREGTECH_CAPE_TEXTURE); // Anne-Marie
        unlockCape(UUID.fromString("5c2933b3-5340-4356-81e7-783c53bd7845"), GREGTECH_CAPE_TEXTURE); // Tech22
        unlockCape(UUID.fromString("e6e784af-bd04-46ad-8141-47b8b9102cb9"), GREGTECH_CAPE_TEXTURE); // Tictim
        unlockCape(UUID.fromString("2fa297a6-7803-4629-8360-7059155cf43e"), GREGTECH_CAPE_TEXTURE); // KilaBash
        unlockCape(UUID.fromString("56bd41d0-06ef-4ed7-ab48-926ce45651f9"), GREGTECH_CAPE_TEXTURE); // Zalgo239
        unlockCape(UUID.fromString("2c69579f-a7fa-46ad-814e-9837e01215c1"), GREGTECH_CAPE_TEXTURE); // Z_orbatron
        unlockCape(UUID.fromString("3dbb689e-edcf-41b9-9c09-6ae4ebb6ca5b"), GREGTECH_CAPE_TEXTURE); // M_W_K

        // GT:CEu Modern devs
        unlockCape(UUID.fromString("274846e6-1d07-4e59-8dea-f4f73e76f9fb"), GREGTECH_CAPE_TEXTURE); // DilithiumThoride
        unlockCape(UUID.fromString("c43b3c3d-7da6-4c2b-b335-703fce2ed795"), GREGTECH_CAPE_TEXTURE); // Ghostipedia
        unlockCape(UUID.fromString("fe4bafe8-8ea9-494a-b4e9-29397cea89fc"), GREGTECH_CAPE_TEXTURE); // Gustavo
        unlockCape(UUID.fromString("c18c1d7f-3174-42c6-81dc-3c7ff9f720c3"), GREGTECH_CAPE_TEXTURE); // jurrejelle
        unlockCape(UUID.fromString("29f1e04c-58d8-4a3b-9eff-f85be7825256"), GREGTECH_CAPE_TEXTURE); // kross000
        unlockCape(UUID.fromString("5cb66945-2ca4-498d-8c9a-29a676769363"), GREGTECH_CAPE_TEXTURE); // omergunr100
        unlockCape(UUID.fromString("f76fc8b3-ac6b-44b9-9023-76edaf3d5909"), GREGTECH_CAPE_TEXTURE); // spicierspace153
        unlockCape(UUID.fromString("24ab5496-0c9d-45d7-bfa6-c57760263be6"), GREGTECH_CAPE_TEXTURE); // TarLaboratories
        unlockCape(UUID.fromString("60057953-6a71-4f11-9e72-bb0c81fa0085"), GREGTECH_CAPE_TEXTURE); // ursamina
        unlockCape(UUID.fromString("3a27782d-6864-4814-a9fe-7c6931f29a8a"), GREGTECH_CAPE_TEXTURE); // YoungOnion
        markDirty();
    }

    public static ResourceLocation getPlayerCape(UUID uuid) {
        return WORN_CAPES.get(uuid);
    }

    private static boolean dirty;

    /** Write the cape file at the next overworld save instead of on the server thread right away. */
    public static void markDirty() {
        dirty = true;
    }

    /** Write the cape file if anything changed since the last write. */
    public static void saveIfDirty() {
        if (dirty) save();
    }

    public static void save() {
        dirty = false;
        NBTTagCompound comp = new NBTTagCompound();
        NBTTagList unlockedCapesTag = new NBTTagList();
        for (Map.Entry<UUID, List<ResourceLocation>> entry : UNLOCKED_CAPES.entrySet()) {
            for (ResourceLocation cape : entry.getValue()) {
                String capeLocation = cape.toString();

                NBTTagCompound tag = new NBTTagCompound();

                tag.setString("Cape", capeLocation);
                tag.setUniqueId("UUID", entry.getKey());

                unlockedCapesTag.appendTag(tag);
            }
        }
        comp.setTag("UnlockedCapesValList", unlockedCapesTag);

        NBTTagList wornCapesTag = new NBTTagList();
        for (Map.Entry<UUID, ResourceLocation> entry : WORN_CAPES.entrySet()) {
            if (entry.getValue() == null) continue;
            String capeLocation = entry.getValue().toString();

            NBTTagCompound tag = new NBTTagCompound();

            tag.setString("Cape", capeLocation);
            tag.setUniqueId("UUID", entry.getKey());

            wornCapesTag.appendTag(tag);
        }
        comp.setTag("WornCapesValList", wornCapesTag);
        try {
            CompressedStreamTools.safeWrite(
                    comp,
                    new File(
                            FMLCommonHandler.instance()
                                    .getMinecraftServerInstance()
                                    .getWorld(0)
                                    .getSaveHandler()
                                    .getWorldDirectory(),
                            "gregtech_cape.dat"));
        } catch (IOException exception) {
            GTLog.logger.error(exception);
        }
    }

    public static void load() {
        NBTTagCompound comp = null;
        try {
            comp = CompressedStreamTools.read(new File(
                    FMLCommonHandler.instance()
                            .getMinecraftServerInstance()
                            .getWorld(0)
                            .getSaveHandler()
                            .getWorldDirectory(),
                    "gregtech_cape.dat"));
        } catch (IOException exception) {
            GTLog.logger.error(exception);
        }
        clearMaps();
        if (comp == null) {
            registerDevCapes();
            return;
        }
        NBTTagList unlockedCapesTag = comp.getTagList("UnlockedCapesValList", Constants.NBT.TAG_COMPOUND);
        for (int i = 0; i < unlockedCapesTag.tagCount(); i++) {
            NBTTagCompound tag = unlockedCapesTag.getCompoundTagAt(i);
            String capeLocation = tag.getString("Cape");
            if (capeLocation.isEmpty()) continue;
            UUID uuid = tag.getUniqueId("UUID");

            List<ResourceLocation> capes = UNLOCKED_CAPES.get(uuid);
            if (capes == null) {
                capes = new ArrayList<>();
            }
            capes.add(new ResourceLocation(capeLocation));
            UNLOCKED_CAPES.put(uuid, capes);
        }

        NBTTagList wornCapesTag = comp.getTagList("WornCapesValList", Constants.NBT.TAG_COMPOUND);
        for (int i = 0; i < wornCapesTag.tagCount(); i++) {
            NBTTagCompound tag = wornCapesTag.getCompoundTagAt(i);
            String capeLocation = tag.getString("Cape");
            if (capeLocation.isEmpty()) continue;
            UUID uuid = tag.getUniqueId("UUID");
            WORN_CAPES.put(uuid, new ResourceLocation(capeLocation));
        }
        registerDevCapes();
    }

    public static void checkAdvancements(World world) {
        registerCape(GTUtility.gregtechId("ultimate_voltage/74_wetware_mainframe"), GREGTECH_CAPE_TEXTURE, world);
        registerCape(GTUtility.gregtechId("steam/12_electronic_circuit"), RED_CAPE_TEXTURE, world);
        registerCape(GTUtility.gregtechId("high_voltage/82_large_chemical_reactor"), YELLOW_CAPE_TEXTURE, world);
        registerCape(GTUtility.gregtechId("ludicrous_voltage/60_fusion"), GREEN_CAPE_TEXTURE, world);
        for (Tuple<ResourceLocation, ResourceLocation> tuple : pendingCapes) {
            registerCape(tuple.getFirst(), tuple.getSecond(), world);
        }
        FREE_CAPES.addAll(pendingFreeCapes);
        FREE_CAPES.add(ACE_CAPE_TEXTURE);
        FREE_CAPES.add(AGENDER_CAPE_TEXTURE);
        FREE_CAPES.add(AROMANTIC_CAPE_TEXTURE);
        FREE_CAPES.add(BI_CAPE_TEXTURE);
        FREE_CAPES.add(GENDERFLUID_CAPE_TEXTURE);
        FREE_CAPES.add(GENDERQUEER_CAPE_TEXTURE);
        FREE_CAPES.add(INTERSEX_CAPE_TEXTURE);
        FREE_CAPES.add(LESBIAN_CAPE_TEXTURE);
        FREE_CAPES.add(NONBINARY_CAPE_TEXTURE);
        FREE_CAPES.add(PAN_CAPE_TEXTURE);
        FREE_CAPES.add(RAINBOW_CAPE_TEXTURE);
        FREE_CAPES.add(TRANS_CAPE_TEXTURE);
    }

    /**
     * Allows one to check what capes a specific player has unlocked through CapesRegistry.
     *
     * @param uuid The player data used to get what capes the player has through internal maps.
     * @return A list of ResourceLocations containing the cape textures that the player has unlocked.
     */
    public static List<ResourceLocation> getUnlockedCapes(UUID uuid) {
        return UNLOCKED_CAPES.getOrDefault(uuid, Collections.emptyList());
    }

    /**
     * Links an advancement with a cape, which allows a player to unlock it when they receive the advancement.
     * This should only be called on world load, since advancements are only accessible then.
     *
     * @param advancement A ResourceLocation pointing to the advancement that is to be used for getting a cape.
     * @param cape        The ResourceLocation that points to the cape that can be unlocked through the advancement.
     * @param world       The world that may contain the advancement used for getting a cape.
     */
    public static void registerCape(ResourceLocation advancement, ResourceLocation cape, World world) {
        if (!world.isRemote) {
            AdvancementManager advManager = ((WorldServer) world).getAdvancementManager();
            Advancement advObject = advManager.getAdvancement(advancement);
            if (advObject != null) {
                CAPE_ADVANCEMENTS.put(advObject, cape);
            }
        }
    }

    /**
     * Adds a cape that will always be unlocked for all players.
     *
     * @param cape A ResourceLocation pointing to the cape texture.
     */
    public static void addFreeCape(ResourceLocation cape) {
        FREE_CAPES.add(cape);
    }

    private static final List<Tuple<ResourceLocation, ResourceLocation>> pendingCapes = new ArrayList<>();
    private static final List<ResourceLocation> pendingFreeCapes = new ArrayList<>();

    /** Queues registration until advancement/world data exists; callable by every authoring frontend. */
    public static void registerCape(String advancement, String cape) {
        pendingCapes.add(new Tuple<>(new ResourceLocation(advancement), new ResourceLocation(cape)));
    }

    public static void registerFreeCape(String cape) {
        pendingFreeCapes.add(new ResourceLocation(cape));
    }

    /**
     * Automatically gives a cape to a player, which may be used for a reward for something other than an advancement
     * DOES NOT SAVE AUTOMATICALLY; PLEASE CALL SAVE AFTER THIS FUNCTION IS USED IF THIS DATA IS MEANT TO PERSIST.
     *
     * @param uuid The UUID of the player to be given the cape.
     * @param cape The ResourceLocation that holds the cape used here.
     */
    public static void unlockCape(UUID uuid, ResourceLocation cape) {
        List<ResourceLocation> capes = UNLOCKED_CAPES.get(uuid);
        if (capes == null) {
            capes = new ArrayList<>();
        } else if (capes.contains(cape)) return;
        capes.add(cape);
        UNLOCKED_CAPES.put(uuid, capes);
    }

    public static void unlockCapeOnAdvancement(EntityPlayer player, Advancement advancement) {
        if (CAPE_ADVANCEMENTS.containsKey(advancement)) {
            unlockCape(player.getPersistentID(), CAPE_ADVANCEMENTS.get(advancement));
            player.sendMessage(new TextComponentTranslation("gregtech.chat.cape"));
            markDirty();
        }
    }

    public static void clearMaps() {
        UNLOCKED_CAPES.clear();
        WORN_CAPES.clear();
    }

    @SideOnly(Side.CLIENT)
    public static void giveRawCape(UUID uuid, ResourceLocation cape) {
        WORN_CAPES.put(uuid, cape);
    }

    public static void giveCape(UUID uuid, ResourceLocation cape) {
        WORN_CAPES.put(uuid, cape);
        GregTechAPI.networkHandler.sendToAll(new PacketNotifyCapeChange(uuid, cape));
        markDirty();
    }

    // For loading capes when the player logs in, so that it's synced to the clients.
    public static void loadWornCapeOnLogin(EntityPlayer player) {
        if (player instanceof EntityPlayerMP) {
            UUID uuid = player.getPersistentID();
            GregTechAPI.networkHandler.sendToAll(new PacketNotifyCapeChange(uuid, WORN_CAPES.get(uuid))); // sync to
            // others
            for (EntityPlayerMP otherPlayer : FMLCommonHandler.instance()
                    .getMinecraftServerInstance()
                    .getPlayerList()
                    .getPlayers()) { // sync to login
                uuid = otherPlayer.getPersistentID();
                GregTechAPI.networkHandler.sendTo(
                        new PacketNotifyCapeChange(uuid, WORN_CAPES.get(uuid)), (EntityPlayerMP) player);
            }
        }
    }

    // Runs on login, and looks for any advancements that give the player a cape that the player doesn't already have.
    public static void detectNewCapes(EntityPlayer player) {
        if (player instanceof EntityPlayerMP) {
            for (Map.Entry<Advancement, ResourceLocation> capeEntry : CAPE_ADVANCEMENTS.entrySet()) {
                if ((UNLOCKED_CAPES.get(player.getPersistentID()) == null
                                || !UNLOCKED_CAPES.get(player.getPersistentID()).contains(capeEntry.getValue()))
                        && ((EntityPlayerMP) player)
                                .getAdvancements()
                                .getProgress(capeEntry.getKey())
                                .isDone()) {
                    unlockCapeOnAdvancement(player, capeEntry.getKey());
                }
            }
            if (UNLOCKED_CAPES.get(player.getPersistentID()) == null
                    || !new HashSet<>(UNLOCKED_CAPES.get(player.getPersistentID())).containsAll(FREE_CAPES)) {
                for (ResourceLocation cape : FREE_CAPES) {
                    unlockCape(player.getPersistentID(), cape);
                }
                markDirty();
            }
        }
    }
}
