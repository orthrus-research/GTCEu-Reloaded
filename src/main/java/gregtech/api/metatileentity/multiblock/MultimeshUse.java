package gregtech.api.metatileentity.multiblock;

import net.minecraft.world.World;
import net.minecraftforge.fml.common.FMLCommonHandler;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/**
 * Whether large machines use their models at all: a choice of the server, for all its worlds. A server reads it once,
 * as it starts, since machines that share a wall and machines that own theirs cannot change places while they run. A
 * client is told by the server as it joins. The two are apart, as a client may run a server of its own.
 */
@ApiStatus.Internal
public final class MultimeshUse {

    // off until a server has said, as the setting is by default
    private static volatile boolean server = false;
    private static volatile boolean client = false;

    private MultimeshUse() {}

    /** @return whether machines in a world use their models */
    static boolean in(@NotNull World world) {
        return world.isRemote ? client : server;
    }

    /**
     * For a structure that differs with the choice, as it is made: a machine has no world yet then.
     *
     * @return whether machines on the side that asks use their models
     */
    public static boolean onThisSide() {
        return FMLCommonHandler.instance().getEffectiveSide().isClient() ? client : server;
    }

    /** @return whether the server of this game uses models */
    public static boolean onServer() {
        return server;
    }

    /** @return whether the server this client plays on uses models, as it last said */
    public static boolean onClient() {
        return client;
    }

    /** Sets what the server that starts now does, before it loads a world. */
    public static void setOnServer(boolean used) {
        server = used;
    }

    /** Takes what the server this client joins has said. */
    public static void setOnClient(boolean used) {
        client = used;
    }
}
