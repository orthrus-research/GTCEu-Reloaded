package gregtech.api.metatileentity.multiblock;

import gregtech.api.metatileentity.interfaces.IGregTechTileEntity;
import gregtech.api.util.GTLog;
import gregtech.api.util.world.LoadedWorld;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.storage.WorldSavedData;
import net.minecraftforge.common.util.Constants.NBT;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Which blocks belong to which formed multiblock, in one world, saved with it. It holds one
 * {@link StructureRecord} for each formed machine, also while the machine is not loaded. The controllers keep it up
 * to date as they are checked; nothing here works by the tick, and nothing here loads a part of the world.
 * <p>
 * A file that cannot be read, or that a newer version wrote, is copied beside itself as soon as it is opened and the
 * register starts empty. Where no copy can be made, the register is never saved over the file.
 */
public final class StructureRegister extends WorldSavedData {

    static final String DATA_ID_BASE = "gregtech.structures";
    static final int VERSION = 1;

    private final Map<BlockPos, StructureRecord> records = new HashMap<>();
    /** The records with owned positions in each cube. */
    private final Map<BlockPos, List<StructureRecord>> byCube = new HashMap<>();
    /** The records whose controller is in each cube. */
    private final Map<BlockPos, List<StructureRecord>> byHome = new HashMap<>();

    /**
     * The controllers of recorded machines that were looked at and may not form. Nobody is told of these machines. This
     * is not saved: a server that starts again finds it out as it looks at them.
     */
    private final Set<BlockPos> refused = new HashSet<>();

    private final List<Listener> listeners = new ArrayList<>();
    private long nextId = 1;

    private boolean opened;
    private boolean read;
    private boolean keepFile;
    private String problem;

    public StructureRegister(String name) {
        super(name);
    }

    /**
     * Told of every change to the machines that stand. One that is refused counts as removed, though its record may be
     * kept, and as added once it forms again.
     */
    public interface Listener {

        void added(@NotNull StructureRecord record);

        void replaced(@NotNull StructureRecord old, @NotNull StructureRecord record);

        void removed(@NotNull StructureRecord record);
    }

    /** @return the register of a world, or null on the client and in a world that keeps no data */
    public static @Nullable StructureRegister get(@NotNull World world) {
        if (world.isRemote || world.getMapStorage() == null) return null;
        int dimension = world.provider.getDimension();
        String id = dimension == 0 ? DATA_ID_BASE : DATA_ID_BASE + '.' + dimension;
        StructureRegister register;
        try {
            register = (StructureRegister) world.loadData(StructureRegister.class, id);
        } catch (OutOfMemoryError e) {
            // a damaged length in the file asks for more than there is, and the game catches only exceptions
            GTLog.logger.error("Reading {} ran out of memory", id, e);
            register = new StructureRegister(id);
            world.setData(id, register);
        }
        if (register == null) {
            register = new StructureRegister(id);
            register.opened = true;
            world.setData(id, register);
        } else if (!register.opened) {
            register.open(world);
        }
        return register;
    }

    /** Looks at what reading the file came to. The game reads nothing of a file it cannot decompress. */
    private void open(World world) {
        this.opened = true;
        if (!this.read) this.problem = "it could not be read";
        if (this.problem == null) return;

        // never saved over the file until a copy is there, however making it fails
        this.keepFile = true;
        File file = world.getSaveHandler().getMapFileFromName(this.mapName);
        try {
            File copy = copyBeside(file);
            this.keepFile = false;
            GTLog.logger.error(
                    "Starting an empty structure register: {} was not used because {}. A copy of it is kept as {}",
                    file,
                    this.problem,
                    copy.getName());
        } catch (IOException e) {
            GTLog.logger.error(
                    "Starting an empty structure register that will not be saved: {} was not used because {},"
                            + " and no copy of it could be made",
                    file,
                    this.problem,
                    e);
        }
    }

    /** Copies a file to the first free name beside it, unless a copy with the same content is there already. */
    private static File copyBeside(File file) throws IOException {
        for (int i = 0; ; i++) {
            File copy = new File(file.getPath() + ".kept" + (i == 0 ? "" : "." + i));
            if (!copy.exists()) {
                Files.copy(file.toPath(), copy.toPath());
                return copy;
            }
            if (Files.mismatch(file.toPath(), copy.toPath()) == -1) return copy;
        }
    }

    public void addListener(@NotNull Listener listener) {
        this.listeners.add(listener);
    }

    public void removeListener(@NotNull Listener listener) {
        this.listeners.remove(listener);
    }

    /** @return the record of the machine whose controller stands here, or null */
    public @Nullable StructureRecord get(@NotNull BlockPos controller) {
        return this.records.get(controller);
    }

    public @NotNull Collection<StructureRecord> all() {
        return List.copyOf(this.records.values());
    }

    /**
     * @param cube the position of a cube, counted in cubes
     * @return the records that own a position in it
     */
    public @NotNull List<StructureRecord> inCube(@NotNull BlockPos cube) {
        List<StructureRecord> found = this.byCube.get(cube);
        return found == null ? List.of() : List.copyOf(found);
    }

    /**
     * @param cube the position of a cube, counted in cubes
     * @return the records that own a position in it, without those of refused machines
     */
    public @NotNull List<StructureRecord> standingInCube(@NotNull BlockPos cube) {
        List<StructureRecord> found = inCube(cube);
        if (this.refused.isEmpty()) return found;
        return found.stream()
                .filter(record -> !this.refused.contains(record.controller()))
                .toList();
    }

    /**
     * A position stays with the machine that already uses it: one that the asking machine does not own yet is taken
     * if any other machine owns it, whichever of the two formed first. Where both records own it already, the machine
     * recorded first keeps it.
     *
     * @param controller where the machine that asks has its controller
     * @param machine    its registry name
     * @param hasModel   whether that machine has a model
     * @param cells      the positions it needs, as a record holds them
     * @return a position among them that is taken, where either of the two machines has a model, or null
     */
    @Nullable
    BlockPos findTaken(
            @NotNull BlockPos controller,
            @NotNull String machine,
            boolean hasModel,
            @NotNull Map<BlockPos, short[]> cells) {
        StructureRecord own = this.records.get(controller);
        for (Map.Entry<BlockPos, short[]> cube : cells.entrySet()) {
            for (StructureRecord other : this.byCube.getOrDefault(cube.getKey(), List.of())) {
                if (other == own || !hasModel && other.model().isEmpty()) continue;
                // a record left by another machine that stood here gives this one nothing
                short[] kept = own != null && own.machine().equals(machine) && own.id() < other.id()
                        ? own.cells().get(cube.getKey())
                        : null;
                BlockPos taken = other.firstShared(cube.getKey(), cube.getValue(), kept);
                if (taken != null) return taken;
            }
        }
        return null;
    }

    /** @return the records that were recorded after this one and own one of its positions, where either has a model */
    @NotNull
    List<StructureRecord> laterSharing(@NotNull StructureRecord record) {
        List<StructureRecord> later = new ArrayList<>();
        record.cells().forEach((cube, indices) -> {
            for (StructureRecord other : this.byCube.getOrDefault(cube, List.of())) {
                if (other.id() <= record.id()
                        || record.model().isEmpty() && other.model().isEmpty()) continue;
                if (other.firstShared(cube, indices, null) != null && !later.contains(other)) later.add(other);
            }
        });
        return later;
    }

    /**
     * Records a formed machine. The one already recorded for this controller keeps its id; a record of another machine
     * that stood there is removed, and this one is new. A refused machine stands again.
     */
    @NotNull
    StructureRecord put(
            @NotNull BlockPos controller,
            @NotNull String machine,
            @NotNull EnumFacing front,
            @NotNull EnumFacing up,
            boolean mirrored,
            int count,
            @NotNull String model,
            @NotNull Map<String, String> fitted,
            @NotNull Map<BlockPos, short[]> cells) {
        StructureRecord there = this.records.get(controller);
        if (there != null && !there.machine().equals(machine)) remove(controller);
        StructureRecord old = this.records.get(controller);
        boolean returns = this.refused.remove(controller);
        if (old != null && old.says(machine, front, up, mirrored, count, model, fitted, cells)) {
            if (returns) added(old);
            return old;
        }
        StructureRecord record = new StructureRecord(
                old == null ? this.nextId++ : old.id(),
                controller,
                machine,
                front,
                up,
                mirrored,
                count,
                model,
                fitted,
                cells);
        if (old != null) unindex(old);
        index(record);
        markDirty();

        if (old == null || returns) added(record);
        else List.copyOf(this.listeners).forEach(listener -> listener.replaced(old, record));
        return record;
    }

    private void added(StructureRecord record) {
        List.copyOf(this.listeners).forEach(listener -> listener.added(record));
    }

    private void removed(StructureRecord record) {
        List.copyOf(this.listeners).forEach(listener -> listener.removed(record));
    }

    /** Keeps the record of a machine that was not let form, and has nobody told of it until it is put again. */
    void refuse(@NotNull BlockPos controller) {
        StructureRecord record = this.records.get(controller);
        if (record != null && this.refused.add(record.controller())) removed(record);
    }

    void remove(@NotNull BlockPos controller) {
        StructureRecord old = this.records.get(controller);
        if (old == null) return;
        unindex(old);
        markDirty();
        // who was told that a refused machine is gone is not told again
        if (!this.refused.remove(controller)) removed(old);
    }

    /** @return whether every cube this record owns a position in is loaded */
    static boolean isAllLoaded(@NotNull World world, @NotNull StructureRecord record) {
        return record.cells().keySet().stream()
                .allMatch(cube -> LoadedWorld.isLoaded(
                        world, new BlockPos(cube.getX() << 4, cube.getY() << 4, cube.getZ() << 4)));
    }

    /**
     * To be called when a cube has loaded: forgets each machine recorded with its controller in the cube, where the
     * controller of that machine does not stand there now.
     *
     * @param tiles the tile entities of the cube, by position
     */
    public void cubeLoaded(int x, int y, int z, @NotNull Function<BlockPos, TileEntity> tiles) {
        List<StructureRecord> home = this.byHome.get(new BlockPos(x, y, z));
        if (home == null) return;
        for (StructureRecord record : List.copyOf(home)) {
            if (!(tiles.apply(record.controller()) instanceof IGregTechTileEntity tile)
                    || !(tile.getMetaTileEntity() instanceof MultiblockControllerBase machine)
                    || !machine.metaTileEntityId.toString().equals(record.machine())) {
                remove(record.controller());
            }
        }
    }

    private void index(StructureRecord record) {
        this.records.put(record.controller(), record);
        for (BlockPos cube : record.cells().keySet()) {
            this.byCube.computeIfAbsent(cube, key -> new ArrayList<>()).add(record);
        }
        this.byHome
                .computeIfAbsent(StructureRecord.cubeOf(record.controller()), key -> new ArrayList<>())
                .add(record);
    }

    private void unindex(StructureRecord record) {
        this.records.remove(record.controller());
        for (BlockPos cube : record.cells().keySet()) {
            removeFrom(this.byCube, cube, record);
        }
        removeFrom(this.byHome, StructureRecord.cubeOf(record.controller()), record);
    }

    private static void removeFrom(Map<BlockPos, List<StructureRecord>> map, BlockPos key, StructureRecord record) {
        List<StructureRecord> list = map.get(key);
        if (list == null) return;
        list.removeIf(other -> other == record);
        if (list.isEmpty()) map.remove(key);
    }

    @Override
    public boolean isDirty() {
        return !this.keepFile && super.isDirty();
    }

    @Override
    public void readFromNBT(@NotNull NBTTagCompound nbt) {
        this.read = true;
        int version = nbt.getInteger("version");
        if (version != VERSION) {
            this.problem = version > VERSION
                    ? "version " + version + " of it is newer than this one reads"
                    : "it has no known version";
            return;
        }
        try {
            readRecords(nbt);
        } catch (RuntimeException e) {
            GTLog.logger.error("Bad record in {}", this.mapName, e);
            this.records.clear();
            this.byCube.clear();
            this.byHome.clear();
            this.problem = "a record in it is bad";
        }
    }

    private void readRecords(NBTTagCompound nbt) {
        if (!(nbt.getTag("records") instanceof NBTTagList list)
                || list.tagCount() > 0 && list.getTagType() != NBT.TAG_COMPOUND) {
            throw new IllegalArgumentException("no list of records");
        }
        Set<Long> ids = new HashSet<>();
        long highest = 0;
        for (int i = 0; i < list.tagCount(); i++) {
            StructureRecord record = readRecord(list.getCompoundTagAt(i));
            if (!ids.add(record.id()) || this.records.containsKey(record.controller())) {
                throw new IllegalArgumentException("two records of one id or controller");
            }
            index(record);
            highest = Math.max(highest, record.id());
        }
        // never an id that is in use, whatever the file says
        this.nextId = Math.max(nbt.getLong("nextId"), highest + 1);
    }

    @Override
    public @NotNull NBTTagCompound writeToNBT(@NotNull NBTTagCompound compound) {
        compound.setInteger("version", VERSION);
        compound.setLong("nextId", this.nextId);
        NBTTagList list = new NBTTagList();
        this.records.values().stream()
                .sorted(Comparator.comparingLong(StructureRecord::id))
                .forEach(record -> list.appendTag(writeRecord(record)));
        compound.setTag("records", list);
        return compound;
    }

    static @NotNull NBTTagCompound writeRecord(@NotNull StructureRecord record) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setLong("id", record.id());
        BlockPos pos = record.controller();
        tag.setIntArray("controller", new int[] {pos.getX(), pos.getY(), pos.getZ()});
        tag.setString("machine", record.machine());
        tag.setByte("front", (byte) record.front().getIndex());
        tag.setByte("up", (byte) record.up().getIndex());
        tag.setBoolean("mirrored", record.mirrored());
        tag.setInteger("count", record.count());
        tag.setString("model", record.model());

        NBTTagCompound fitted = new NBTTagCompound();
        record.fitted().forEach(fitted::setString);
        tag.setTag("fitted", fitted);

        // four numbers for each cube: its position and how many of the cells that follow are its own
        Map<BlockPos, short[]> cells = new TreeMap<>(record.cells());
        int[] cubes = new int[cells.size() * 4];
        byte[] indices =
                new byte[cells.values().stream().mapToInt(own -> own.length).sum() * 2];
        int cube = 0;
        int cell = 0;
        for (Map.Entry<BlockPos, short[]> entry : cells.entrySet()) {
            cubes[cube++] = entry.getKey().getX();
            cubes[cube++] = entry.getKey().getY();
            cubes[cube++] = entry.getKey().getZ();
            cubes[cube++] = entry.getValue().length;
            for (short index : entry.getValue()) {
                indices[cell++] = (byte) (index >> 8);
                indices[cell++] = (byte) index;
            }
        }
        tag.setIntArray("cubes", cubes);
        tag.setByteArray("cells", indices);
        return tag;
    }

    private static StructureRecord readRecord(NBTTagCompound tag) {
        int[] pos = tag.getIntArray("controller");
        NBTTagCompound fittedTag = tag.getCompoundTag("fitted");
        Map<String, String> fitted = new TreeMap<>();
        for (String place : fittedTag.getKeySet()) {
            fitted.put(place, fittedTag.getString(place));
        }

        if (pos.length != 3) throw new IllegalArgumentException("a controller position of " + pos.length + " numbers");
        Map<BlockPos, short[]> cells = readCells(tag.getIntArray("cubes"), tag.getByteArray("cells"));

        return new StructureRecord(
                tag.getLong("id"),
                new BlockPos(pos[0], pos[1], pos[2]),
                tag.getString("machine"),
                EnumFacing.VALUES[tag.getByte("front")],
                EnumFacing.VALUES[tag.getByte("up")],
                tag.getBoolean("mirrored"),
                tag.getInteger("count"),
                tag.getString("model"),
                fitted,
                cells);
    }

    /** Nothing is allocated by a count of the file before all of them are seen to fit the cells that are there. */
    private static Map<BlockPos, short[]> readCells(int[] cubes, byte[] indices) {
        if (cubes.length % 4 != 0) throw new IllegalArgumentException("a list of cubes of " + cubes.length);
        long total = 0;
        for (int cube = 3; cube < cubes.length; cube += 4) {
            if (cubes[cube] < 1 || cubes[cube] > 4096) {
                throw new IllegalArgumentException("a cube of " + cubes[cube] + " cells");
            }
            total += cubes[cube];
        }
        if (total * 2 != indices.length) {
            throw new IllegalArgumentException(total + " cells counted, " + indices.length + " bytes of them");
        }

        Map<BlockPos, short[]> cells = new HashMap<>();
        int cell = 0;
        for (int cube = 0; cube < cubes.length; cube += 4) {
            short[] own = new short[cubes[cube + 3]];
            int last = -1;
            for (int i = 0; i < own.length; i++, cell += 2) {
                int index = (indices[cell] & 255) << 8 | indices[cell + 1] & 255;
                if (index <= last || index > 4095) throw new IllegalArgumentException("a cell index of " + index);
                last = index;
                own[i] = (short) index;
            }
            if (cells.put(new BlockPos(cubes[cube], cubes[cube + 1], cubes[cube + 2]), own) != null) {
                throw new IllegalArgumentException("a cube listed twice");
            }
        }
        return cells;
    }
}
