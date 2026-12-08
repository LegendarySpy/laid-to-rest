package dev.garon.laidtorest.storage;

import dev.garon.laidtorest.LaidToRest;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import org.jspecify.annotations.Nullable;

/** One NBT file per corpse with temp-file replacement and a last-good backup; like vanilla saves, not atomic with player data. */
public final class CorpseStore {
    private static final Map<MinecraftServer, CorpseStore> OPEN = new IdentityHashMap<>();
    private static final long MAX_RECORD_BYTES = 8L * 1024 * 1024;
    private static final int FLUSH_INTERVAL_TICKS = 600;

    private final MinecraftServer server;
    private final Path corpseDir;
    private final Path quarantineDir;
    private final Path adoptedFile;
    private final Set<UUID> adopted = new HashSet<>();
    private final Map<UUID, CorpseRecord> records = new HashMap<>();
    private final Map<UUID, UUID> projections = new HashMap<>();
    private final Set<UUID> dirty = new HashSet<>();
    private final DeathHistory history;
    private final List<Consumer<CorpseRecord>> listeners = new ArrayList<>();
    private int ticks;

    private CorpseStore(MinecraftServer server) {
        this.server = server;
        Path root = server.getWorldPath(new LevelResource(LaidToRest.MOD_ID));
        this.corpseDir = root.resolve("corpses");
        this.quarantineDir = root.resolve("quarantine");
        this.adoptedFile = root.resolve("adopted.txt");
        this.history = new DeathHistory(root.resolve("history"), server.registryAccess(), server.getFixerUpper());
    }

    public static void open(MinecraftServer server) {
        CorpseStore store = new CorpseStore(server);
        store.loadAll();
        OPEN.put(server, store);
    }

    public static void close(MinecraftServer server) {
        CorpseStore store = OPEN.remove(server);
        if (store != null) {
            store.flush();
        }
    }

    public static CorpseStore get(MinecraftServer server) {
        CorpseStore store = OPEN.get(server);
        if (store == null) {
            throw new IllegalStateException("Laid to Rest store is not open for this server");
        }
        return store;
    }

    public static @Nullable CorpseStore getIfOpen(MinecraftServer server) {
        return OPEN.get(server);
    }

    public MinecraftServer server() {
        return server;
    }

    public DeathHistory history() {
        return history;
    }

    // ---- records ----

    public @Nullable CorpseRecord get(UUID corpseId) {
        return records.get(corpseId);
    }

    public Collection<CorpseRecord> all() {
        return records.values();
    }

    /** Persists a new record. Returns false, without registering it, if it could not be written. */
    public boolean create(CorpseRecord record) {
        if (!write(record)) {
            return false;
        }
        records.put(record.id, record);
        notifyChanged(record);
        return true;
    }

    /** Writes a custody change now. A failed write is logged; the in-memory record remains authoritative. */
    public boolean commit(CorpseRecord record) {
        record.revision++;
        dirty.remove(record.id);
        boolean written = write(record);
        notifyChanged(record);
        return written;
    }

    /** Whether a body from another corpse mod was already taken in, even if its record has since been recovered and deleted. */
    public boolean isAdopted(UUID foreignId) {
        return adopted.contains(foreignId);
    }

    /** Returns false if the marker could not be written, so the caller leaves the foreign body for a later retry. */
    public boolean markAdopted(UUID foreignId) {
        if (adopted.contains(foreignId)) {
            return true;
        }
        try {
            Files.createDirectories(adoptedFile.getParent());
            Files.writeString(adoptedFile, foreignId + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            adopted.add(foreignId);
            return true;
        } catch (IOException e) {
            LaidToRest.LOG.warn("Could not record adopted body {}", foreignId, e);
            return false;
        }
    }

    /** Marks non-custody state (position, age, environment) to be written with the next batch. */
    public void markDirty(CorpseRecord record) {
        dirty.add(record.id);
    }

    /** Forgets a fully recovered record and deletes its file. */
    public void complete(CorpseRecord record) {
        if (record.hasOutstanding()) {
            throw new IllegalStateException("complete() on a record with outstanding custody");
        }
        records.remove(record.id);
        projections.remove(record.id);
        dirty.remove(record.id);
        try {
            Files.deleteIfExists(file(record.id));
            Files.deleteIfExists(backup(record.id));
        } catch (IOException e) {
            LaidToRest.LOG.warn("Could not delete completed corpse file {}", record.id, e);
        }
    }

    // ---- projections ----

    /** Claims the projection slot for a corpse. Returns false if another live entity already owns it. */
    public boolean bindProjection(UUID corpseId, UUID entityId, java.util.function.Predicate<UUID> isLive) {
        UUID current = projections.get(corpseId);
        if (current != null && !current.equals(entityId) && isLive.test(current)) {
            return false;
        }
        projections.put(corpseId, entityId);
        return true;
    }

    public void releaseProjection(UUID corpseId, UUID entityId) {
        projections.remove(corpseId, entityId);
    }

    public @Nullable UUID projection(UUID corpseId) {
        return projections.get(corpseId);
    }

    // ---- change listeners ----

    public void addListener(Consumer<CorpseRecord> listener) {
        listeners.add(listener);
    }

    private void notifyChanged(CorpseRecord record) {
        for (Consumer<CorpseRecord> l : listeners) {
            try {
                l.accept(record);
            } catch (RuntimeException e) {
                LaidToRest.LOG.error("Corpse change listener failed", e);
            }
        }
    }

    // ---- io ----

    public void tick() {
        if (++ticks >= FLUSH_INTERVAL_TICKS) {
            ticks = 0;
            flushDirty();
        }
    }

    public void flush() {
        flushDirty();
    }

    private void flushDirty() {
        for (UUID id : List.copyOf(dirty)) {
            CorpseRecord r = records.get(id);
            if (r != null) {
                write(r);
            }
        }
        dirty.clear();
    }

    private Path file(UUID id) {
        return corpseDir.resolve(id + ".dat");
    }

    private Path backup(UUID id) {
        return corpseDir.resolve(id + ".dat_old");
    }

    private boolean write(CorpseRecord record) {
        try {
            Files.createDirectories(corpseDir);
            CompoundTag tag = record.save(server.registryAccess());
            Path tmp = Files.createTempFile(corpseDir, record.id.toString(), ".tmp");
            NbtIo.writeCompressed(tag, tmp);
            Path target = file(record.id);
            if (Files.exists(target)) {
                Files.move(target, backup(record.id), StandardCopyOption.REPLACE_EXISTING);
            }
            Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE);
            return true;
        } catch (IOException | RuntimeException e) {
            LaidToRest.LOG.error("Failed to save corpse record {}", record.id, e);
            return false;
        }
    }

    /** Writes to a temp file first, so a crash mid-write leaves the previous file intact. */
    static void writeNbt(CompoundTag tag, Path dir, Path target) throws IOException {
        Files.createDirectories(dir);
        Path tmp = Files.createTempFile(dir, target.getFileName().toString(), ".tmp");
        NbtIo.writeCompressed(tag, tmp);
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    private void loadAll() {
        try {
            if (Files.isRegularFile(adoptedFile)) {
                boolean damaged = !Files.readString(adoptedFile).isEmpty() && !Files.readString(adoptedFile).endsWith("\n");
                for (String line : Files.readAllLines(adoptedFile)) {
                    if (line.isBlank()) {
                        continue;
                    }
                    try {
                        adopted.add(UUID.fromString(line.trim()));
                    } catch (IllegalArgumentException e) {
                        damaged = true;
                    }
                }
                if (damaged) {
                    Path tmp = Files.createTempFile(adoptedFile.getParent(), "adopted", ".tmp");
                    Files.writeString(tmp, adopted.stream().map(UUID::toString).collect(Collectors.joining("\n", "", "\n")));
                    Files.move(tmp, adoptedFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                }
            }
        } catch (IOException e) {
            LaidToRest.LOG.warn("Could not read adopted bodies from {}", adoptedFile, e);
        }
        if (Files.isDirectory(corpseDir)) {
            try (DirectoryStream<Path> files = Files.newDirectoryStream(corpseDir, "*.dat")) {
                for (Path f : files) {
                    loadOne(f);
                }
            } catch (IOException e) {
                LaidToRest.LOG.error("Could not list corpse records in {}", corpseDir, e);
            }
        }
        LaidToRest.LOG.info("Laid to Rest loaded {} corpse records", records.size());
    }

    private void loadOne(Path f) {
        CorpseRecord r = tryRead(f);
        if (r == null) {
            Path old = f.resolveSibling(f.getFileName() + "_old");
            r = Files.exists(old) ? tryRead(old) : null;
            if (r != null) {
                LaidToRest.LOG.warn("Recovered corpse record {} from its last-good backup", r.id);
            } else {
                quarantine(f);
                return;
            }
        }
        if (r.lifecycle == CorpseRecord.Lifecycle.RECOVERED && !r.hasOutstanding()) {
            records.put(r.id, r);
            complete(r);
            return;
        }
        records.put(r.id, r);
    }

    private @Nullable CorpseRecord tryRead(Path f) {
        try {
            CompoundTag tag = NbtIo.readCompressed(f, NbtAccounter.create(MAX_RECORD_BYTES));
            return CorpseRecord.load(tag, server.registryAccess(), server.getFixerUpper());
        } catch (IOException | RuntimeException e) {
            LaidToRest.LOG.error("Could not read corpse record {}", f, e);
            return null;
        }
    }

    private void quarantine(Path f) {
        try {
            Files.createDirectories(quarantineDir);
            Files.move(f, quarantineDir.resolve(f.getFileName()), StandardCopyOption.REPLACE_EXISTING);
            LaidToRest.LOG.error("Moved unreadable corpse record {} to {} for operator repair", f.getFileName(), quarantineDir);
        } catch (IOException e) {
            LaidToRest.LOG.error("Could not quarantine {}", f, e);
        }
    }

}
