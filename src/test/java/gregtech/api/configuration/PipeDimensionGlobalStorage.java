package gregtech.api.configuration;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.world.storage.ISaveHandler;
import net.minecraft.world.storage.MapStorage;
import net.minecraft.world.storage.WorldSavedData;

/** A world's data that remembers the names it was asked for. */
final class PipeDimensionGlobalStorage extends MapStorage {

    final Set<String> asked = new HashSet<>();

    PipeDimensionGlobalStorage(ISaveHandler files) {
        super(files);
    }

    @Override
    public WorldSavedData getOrLoadData(Class<? extends WorldSavedData> type, String name) {
        asked.add(name);
        return super.getOrLoadData(type, name);
    }
}
