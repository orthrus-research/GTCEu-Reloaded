package gregtech.kernel.law;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Set;

/**
 * Loads a changed copy of a target, and a copy of the binding that meets it. The other classes of the two packages are
 * loaded anew with them, unchanged, because only classes of one loader reach each other's package-private members. All
 * else comes from the parent.
 */
final class MutantLoader extends ClassLoader {
    private final Class<?> target;
    private final byte[] changed;
    private final Set<String> packages;

    private MutantLoader(Class<?> target, byte[] changed, Class<?> binding) {
        super(binding.getClassLoader());
        this.target = target;
        this.changed = changed;
        this.packages = Set.copyOf(List.of(target.getPackageName(), binding.getPackageName()));
    }

    /** The copy of the binding that works on the changed target. */
    static Class<? extends LawBinding> load(Class<?> target, byte[] changed, Class<? extends LawBinding> binding) {
        MutantLoader loader = new MutantLoader(target, changed, binding);
        if (loader.packages.contains(LawBinding.class.getPackageName())) {
            throw new IllegalArgumentException(
                    binding.getName() + " and its target have to stand outside the package of the harness");
        }
        try {
            loader.loadOwn(target).getDeclaredMethods(); // asking for the methods has the class verified
            return loader.loadOwn(binding).asSubclass(LawBinding.class);
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The class file of a class, as it stands on the class path. */
    static byte[] bytes(Class<?> type) {
        byte[] bytes = bytes(type.getClassLoader(), type.getName());
        if (bytes == null) throw new IllegalArgumentException("There is no class file of " + type.getName());
        return bytes;
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        if (!packages.contains(name.substring(0, Math.max(0, name.lastIndexOf('.'))))) {
            return super.loadClass(name, resolve);
        }
        synchronized (getClassLoadingLock(name)) {
            Class<?> loaded = findLoadedClass(name);
            return loaded != null ? loaded : findClass(name);
        }
    }

    @Override
    protected Class<?> findClass(String name) throws ClassNotFoundException {
        byte[] bytes = name.equals(target.getName()) ? changed : bytes(getParent(), name);
        if (bytes == null) throw new ClassNotFoundException(name);
        return defineClass(name, bytes, 0, bytes.length);
    }

    private Class<?> loadOwn(Class<?> type) throws ClassNotFoundException {
        Class<?> loaded = loadClass(type.getName());
        if (loaded.getClassLoader() != this) {
            throw new IllegalStateException(type.getName() + " was loaded by " + loaded.getClassLoader());
        }
        return loaded;
    }

    private static byte[] bytes(ClassLoader loader, String name) {
        try (InputStream in = loader.getResourceAsStream(name.replace('.', '/') + ".class")) {
            return in == null ? null : in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
