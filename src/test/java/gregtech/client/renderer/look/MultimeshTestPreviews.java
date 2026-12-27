package gregtech.client.renderer.look;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.Set;
import net.minecraft.init.Blocks;
import net.minecraft.util.ResourceLocation;

/**
 * Makes the game's own previews answer in a test: a sample model under a chosen name, taken as baked and wrapped.
 * Closing it gives back what was there.
 */
public final class MultimeshTestPreviews implements AutoCloseable {

    private final Object catalogs;
    private final Object wrapped;

    private MultimeshTestPreviews(Object catalogs, Object wrapped) {
        this.catalogs = catalogs;
        this.wrapped = wrapped;
    }

    /**
     * @return the sample casing model under this name: its own cell at the controller and a slice one block along the
     *         model's x axis
     */
    public static MultimeshTestPreviews install(ResourceLocation name) throws ReflectiveOperationException {
        Field catalogs = field(Multimeshes.class, "baked");
        Field wrapped = field(MultimeshModels.class, "wrapped");
        MultimeshTestPreviews before = new MultimeshTestPreviews(catalogs.get(null), wrapped.get(null));
        catalogs.set(
                null,
                Map.of(
                        name,
                        MultimeshCatalog.bake(
                                MultimeshReader.parse(MultimeshSamples.bytes("accepted/casing.json")),
                                EmissivePolicy.PLAIN,
                                MultimeshTestSprite::new,
                                new MultimeshTestSprite("stand_in"),
                                new Object(),
                                Map.of(),
                                () -> {})));
        wrapped.set(null, Set.of(Blocks.STONE.getDefaultState()));
        return before;
    }

    public static MultimeshHold hold(MultimeshPreview preview) {
        return preview.hold();
    }

    private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    @Override
    public void close() throws ReflectiveOperationException {
        field(Multimeshes.class, "baked").set(null, catalogs);
        field(MultimeshModels.class, "wrapped").set(null, wrapped);
    }
}
