package gregtech.common.mui.widget.prospector;

import com.cleanroommc.modularui.value.sync.SyncHandler;
import gregtech.api.config.GTConfig;
import gregtech.api.unification.OreDictUnifier;
import gregtech.api.unification.ore.OrePrefix;
import gregtech.api.unification.ore.StoneType;
import gregtech.api.unification.stack.MaterialStack;
import gregtech.api.util.GTUtility;
import gregtech.api.util.TextFormattingUtil;
import gregtech.api.util.world.LoadedWorld;
import gregtech.api.worldgen.bedrockFluids.BedrockFluidVeinHandler;
import gregtech.core.network.packets.PacketProspecting;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.fluids.Fluid;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Scans the chunks around the player one per tick on the server and sends each result to the prospector screen.
 * The client sends nothing back. A scan looks only at what is loaded: it never loads or makes a part of the world.
 */
public class ProspectingSyncHandler extends SyncHandler {

    private static final int SCAN = 0;

    private final int chunkRadius;
    private final ProspectorMode mode;
    private int chunkIndex;
    /**
     * The ore name of each block state met in this scan, empty for one that is no ore. A scan reads the same few
     * states many thousand times over, and naming one makes an item of it and looks it up.
     */
    private final Map<IBlockState, String> oreNames = new Reference2ObjectOpenHashMap<>();

    private Consumer<PacketProspecting> receiver;

    public ProspectingSyncHandler(int chunkRadius, @NotNull ProspectorMode mode) {
        this.chunkRadius = chunkRadius;
        this.mode = mode;
    }

    /** Client: where scanned chunks go. */
    public void setReceiver(Consumer<PacketProspecting> receiver) {
        this.receiver = receiver;
    }

    @Override
    public void detectAndSendChanges(boolean init) {
        int side = chunkRadius * 2 - 1;
        if (chunkIndex >= side * side) return;
        EntityPlayer player = getSyncManager().getPlayer();
        PacketProspecting packet = scanChunk(
                player.world, player, chunkIndex / side - chunkRadius + 1, chunkIndex % side - chunkRadius + 1);
        // nothing is sent for a chunk that could not be looked at, and the screen leaves it dark: it is not known to
        // hold nothing
        if (packet != null) syncToClient(SCAN, packet::writePacketData);
        chunkIndex++;
    }

    @Override
    public void readOnClient(int id, PacketBuffer buf) {
        if (id == SCAN) {
            PacketProspecting packet = PacketProspecting.readPacketData(buf);
            if (packet != null && receiver != null) {
                receiver.accept(packet);
            }
        }
    }

    @Override
    public void readOnServer(int id, PacketBuffer buf) {}

    /**
     * Scans the chunk at the given row and column offset from the player's chunk.
     *
     * @return what was found, or null where none of the chunk is loaded
     */
    private @Nullable PacketProspecting scanChunk(World world, EntityPlayer player, int oz, int ox) {
        int playerChunkX = player.chunkCoordX;
        int playerChunkZ = player.chunkCoordZ;
        int chunkX = playerChunkX + ox, chunkZ = playerChunkZ + oz;
        PacketProspecting packet = new PacketProspecting(
                chunkX, chunkZ, playerChunkX, playerChunkZ, (int) player.posX, (int) player.posZ, this.mode);

        switch (mode) {
            case ORE -> {
                if (!scanOres(world, chunkX, chunkZ, MathHelper.floor(player.posY), oreNames, packet)) return null;
            }
            case FLUID -> {
                // a vein belongs to the chunk's place and is kept with the world, not with the chunk
                BedrockFluidVeinHandler.FluidVeinWorldEntry fStack =
                        BedrockFluidVeinHandler.getFluidVeinWorldEntry(world, chunkX, chunkZ);
                if (fStack != null && fStack.getDefinition() != null) {
                    packet.addBlock(
                            0,
                            3,
                            0,
                            TextFormattingUtil.formatNumbers(100.0
                                    * BedrockFluidVeinHandler.getOperationsRemaining(world, chunkX, chunkZ)
                                    / BedrockFluidVeinHandler.MAXIMUM_VEIN_OPERATIONS));
                    packet.addBlock(
                            0, 2, 0, String.valueOf(BedrockFluidVeinHandler.getFluidYield(world, chunkX, chunkZ)));
                    Fluid fluid = BedrockFluidVeinHandler.getFluidInChunk(world, chunkX, chunkZ);
                    if (fluid != null) {
                        packet.addBlock(0, 1, 0, fluid.getName());
                    }
                }
            }
        }
        return packet;
    }

    /**
     * Looks for ores through the part of a chunk that is loaded, as far above and below a height as a prospector
     * looks and no further than the world goes. A world that loads in cubes has loaded only some of the cubes of a
     * chunk, and reading one of the others would load it or make it, so those are left out.
     *
     * @param oreNames the names found so far for each block state, which this adds to
     * @return whether any of the chunk could be looked at
     */
    static boolean scanOres(
            World world,
            int chunkX,
            int chunkZ,
            int height,
            Map<IBlockState, String> oreNames,
            PacketProspecting packet) {
        Chunk chunk = world.getChunkProvider().getLoadedChunk(chunkX, chunkZ);
        if (chunk == null) return false;
        int depth = Math.max(1, GTConfig.get().prospectorDepth());
        // the lowest layer of a world is left out, as it has always been
        int lowest = (int) Math.max(LoadedWorld.minHeight(world) + 1L, (long) height - depth);
        int highest = (int) Math.min(LoadedWorld.maxHeight(world) - 1L, (long) height + depth);
        boolean looked = false;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int cubeY = lowest >> 4; cubeY <= highest >> 4; cubeY++) {
            int from = Math.max(lowest, cubeY << 4), to = Math.min(highest, (cubeY << 4) + 15);
            if (!LoadedWorld.isLoaded(world, pos.setPos(chunkX << 4, from, chunkZ << 4))) continue;
            looked = true;
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    // nothing above the highest block of a column is an ore
                    int top = Math.min(to, chunk.getHeightValue(x, z) - 1);
                    for (int y = from; y <= top; y++) {
                        String name = oreNames.computeIfAbsent(chunk.getBlockState(x, y, z), NAME_OF);
                        if (!name.isEmpty()) packet.addBlock(x, y, z, name);
                    }
                }
            }
        }
        return looked;
    }

    /** Names a block state as an ore, or with the empty name where it is none. */
    private static final Function<IBlockState, String> NAME_OF = state -> {
        ItemStack itemBlock = GTUtility.toItem(state);
        return GTUtility.isOre(itemBlock) ? oreName(itemBlock) : "";
    };

    /** The ore dictionary name an ore block is listed under: its stone type's ore name where it has one. */
    private static String oreName(ItemStack itemBlock) {
        String oreDictString = OreDictUnifier.getOreDictionaryNames(itemBlock).stream()
                .findFirst()
                .orElse("");
        OrePrefix prefix = OreDictUnifier.getPrefix(itemBlock);
        if (prefix != null) {
            for (StoneType type : StoneType.STONE_TYPE_REGISTRY) {
                if (type.processingPrefix == prefix && type.shouldBeDroppedAsItem) {
                    return oreDictString;
                } else if (type.processingPrefix == prefix) {
                    MaterialStack materialStack = OreDictUnifier.getMaterial(itemBlock);
                    if (materialStack != null) {
                        return "ore" + oreDictString.replaceFirst(prefix.name(), "");
                    }
                }
            }
        }
        // probably another mod's ore
        return oreDictString;
    }
}
