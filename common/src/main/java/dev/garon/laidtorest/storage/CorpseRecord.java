package dev.garon.laidtorest.storage;

import com.mojang.datafixers.DataFixer;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import dev.garon.laidtorest.corpse.BodyEnvironment;
import dev.garon.laidtorest.corpse.BodyPose;
import dev.garon.laidtorest.corpse.SceneCause;
import dev.garon.laidtorest.inventory.CustodyEntry;
import dev.garon.laidtorest.inventory.SlotAddress;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.datafix.fixes.References;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** The authoritative server-side state of one death. The corpse entity is only a projection of this. */
public final class CorpseRecord {
    public static final int SCHEMA = 1;
    public static final int MAX_ENTRIES = 512;

    public enum Lifecycle { ACTIVE, RECOVERED, QUARANTINED }

    public final UUID id;
    public final UUID owner;
    public final String ownerName;
    public final ResolvableProfile profile;
    public final ResourceKey<Level> deathDimension;
    public final Vec3 deathPos;
    public final long deathGameTime;
    public final long deathEpochMillis;
    public final Component deathMessage;
    public final String damageType;
    public final SceneCause cause;
    /** Horizontal direction the damage came from, in world degrees (Minecraft yaw convention). */
    public final float damageYaw;
    public final long seed;
    public final int projectileCount;
    public final BodyPose pose;

    public ResourceKey<Level> dimension;
    public Vec3 anchor;
    public BodyEnvironment environment = BodyEnvironment.GROUND;
    public long environmentSince;
    public @Nullable BlockPos burialAnchor;
    public boolean bodyAvailable = true;
    public Lifecycle lifecycle = Lifecycle.ACTIVE;
    public long recoveredEpochMillis;
    public int revision;
    public long loadedAgeTicks;

    private final List<CustodyEntry> entries = new ArrayList<>();
    private int nextEntryId;

    public CorpseRecord(UUID id, UUID owner, String ownerName, ResolvableProfile profile, ResourceKey<Level> deathDimension, Vec3 deathPos,
                        long deathGameTime, long deathEpochMillis, Component deathMessage, String damageType, SceneCause cause,
                        float damageYaw, long seed, int projectileCount, BodyPose pose) {
        this.id = id;
        this.owner = owner;
        this.ownerName = ownerName;
        this.profile = profile;
        this.deathDimension = deathDimension;
        this.deathPos = deathPos;
        this.deathGameTime = deathGameTime;
        this.deathEpochMillis = deathEpochMillis;
        this.deathMessage = deathMessage;
        this.damageType = damageType;
        this.cause = cause;
        this.damageYaw = damageYaw;
        this.seed = seed;
        this.projectileCount = projectileCount;
        this.pose = pose;
        this.dimension = deathDimension;
        this.anchor = deathPos;
        this.environmentSince = deathGameTime;
    }

    public List<CustodyEntry> entries() {
        return Collections.unmodifiableList(entries);
    }

    /** Undoes entries added after the record had {@code size} of them. */
    public void truncateEntries(int size) {
        while (entries.size() > size) {
            entries.remove(entries.size() - 1);
        }
    }

    public CustodyEntry addEntry(SlotAddress origin, ItemStack stack) {
        CustodyEntry e = new CustodyEntry(nextEntryId++, origin, stack);
        entries.add(e);
        return e;
    }

    public @Nullable CustodyEntry entry(int entryId) {
        for (CustodyEntry e : entries) {
            if (e.id() == entryId) {
                return e;
            }
        }
        return null;
    }

    public boolean hasOutstanding() {
        for (CustodyEntry e : entries) {
            if (e.isOutstanding()) {
                return true;
            }
        }
        return false;
    }

    public int outstandingStacks() {
        int n = 0;
        for (CustodyEntry e : entries) {
            if (e.isOutstanding()) {
                n++;
            }
        }
        return n;
    }

    /** Operator-only destruction of remaining contents; logged by the caller. */
    public void deleteContents() {
        entries.clear();
    }

    /** Drops fully recovered entries so the record and menu stay compact. */
    public void compactEntries() {
        entries.removeIf(e -> !e.isOutstanding());
    }

    public boolean isActive() {
        return lifecycle == Lifecycle.ACTIVE;
    }

    // ---- serialization ----

    public CompoundTag save(HolderLookup.Provider registries) {
        RegistryOps<Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
        CompoundTag t = new CompoundTag();
        t.putInt("schema", SCHEMA);
        t.putInt("data_version", dataVersion());
        t.store("id", UUIDUtil.CODEC, id);
        t.store("owner", UUIDUtil.CODEC, owner);
        t.putString("owner_name", ownerName);
        t.store("profile", ResolvableProfile.CODEC, ops, profile);
        t.putString("death_dimension", deathDimension.identifier().toString());
        t.store("death_pos", Vec3.CODEC, deathPos);
        t.putLong("death_game_time", deathGameTime);
        t.putLong("death_epoch_millis", deathEpochMillis);
        t.store("death_message", ComponentSerialization.CODEC, ops, deathMessage);
        t.putString("damage_type", damageType);
        t.putString("cause", cause.name());
        t.putFloat("damage_yaw", damageYaw);
        t.putLong("seed", seed);
        t.putInt("projectiles", projectileCount);
        t.putString("pose", pose.name());
        t.putString("dimension", dimension.identifier().toString());
        t.store("anchor", Vec3.CODEC, anchor);
        t.putString("environment", environment.name());
        t.putLong("environment_since", environmentSince);
        if (burialAnchor != null) {
            t.store("burial_anchor", BlockPos.CODEC, burialAnchor);
        }
        t.putBoolean("body_available", bodyAvailable);
        t.putString("lifecycle", lifecycle.name());
        t.putLong("recovered_epoch_millis", recoveredEpochMillis);
        t.putInt("revision", revision);
        t.putLong("loaded_age", loadedAgeTicks);
        t.putInt("next_entry", nextEntryId);
        ListTag list = new ListTag();
        for (CustodyEntry e : entries) {
            CompoundTag et = new CompoundTag();
            et.putInt("id", e.id());
            et.store("origin", SlotAddress.CODEC, e.origin());
            if (e.isLocked()) {
                et.put("opaque", e.opaquePayload().copy());
                et.putString("error", String.valueOf(e.decodeError()));
            } else if (!e.stack().isEmpty()) {
                DataResult<Tag> encoded = ItemStack.CODEC.encodeStart(ops, e.stack());
                Tag item = encoded.getOrThrow(msg -> new IllegalStateException("Cannot encode " + e.stack() + ": " + msg));
                et.put("item", item);
            } else {
                continue;
            }
            list.add(et);
        }
        t.put("entries", list);
        return t;
    }

    public static CorpseRecord load(CompoundTag t, HolderLookup.Provider registries, DataFixer fixer) {
        RegistryOps<Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
        int schema = t.getIntOr("schema", 0);
        if (schema > SCHEMA) {
            throw new IllegalStateException("Record schema " + schema + " is newer than this version of Laid to Rest (" + SCHEMA + ")");
        }
        int dataVersion = t.getIntOr("data_version", dataVersion());
        UUID id = t.read("id", UUIDUtil.CODEC).orElseThrow(() -> new IllegalStateException("record without id"));
        UUID owner = t.read("owner", UUIDUtil.CODEC).orElseThrow(() -> new IllegalStateException("record without owner"));
        String ownerName = t.getStringOr("owner_name", "?");
        ResolvableProfile profile = t.read("profile", ResolvableProfile.CODEC, ops).orElse(ResolvableProfile.createUnresolved(owner));
        CorpseRecord r = new CorpseRecord(
            id, owner, ownerName, profile,
            dimension(t.getStringOr("death_dimension", "minecraft:overworld")),
            t.read("death_pos", Vec3.CODEC).orElse(Vec3.ZERO),
            t.getLongOr("death_game_time", 0L),
            t.getLongOr("death_epoch_millis", 0L),
            t.read("death_message", ComponentSerialization.CODEC, ops).orElse(Component.empty()),
            t.getStringOr("damage_type", ""),
            parse(SceneCause.class, t.getStringOr("cause", ""), SceneCause.GENERIC),
            t.getFloatOr("damage_yaw", 0f),
            t.getLongOr("seed", 0L),
            t.getIntOr("projectiles", 0),
            parse(BodyPose.class, t.getStringOr("pose", ""), BodyPose.BACK)
        );
        r.dimension = dimension(t.getStringOr("dimension", r.deathDimension.identifier().toString()));
        r.anchor = t.read("anchor", Vec3.CODEC).orElse(r.deathPos);
        r.environment = parse(BodyEnvironment.class, t.getStringOr("environment", ""), BodyEnvironment.GROUND);
        r.environmentSince = t.getLongOr("environment_since", r.deathGameTime);
        r.burialAnchor = t.read("burial_anchor", BlockPos.CODEC).orElse(null);
        r.bodyAvailable = t.getBooleanOr("body_available", true);
        r.lifecycle = parse(Lifecycle.class, t.getStringOr("lifecycle", ""), Lifecycle.ACTIVE);
        r.recoveredEpochMillis = t.getLongOr("recovered_epoch_millis", 0L);
        r.revision = t.getIntOr("revision", 0);
        r.loadedAgeTicks = t.getLongOr("loaded_age", 0L);
        r.nextEntryId = t.getIntOr("next_entry", 0);
        ListTag list = t.getListOrEmpty("entries");
        if (list.size() > MAX_ENTRIES) {
            throw new IllegalStateException("Record " + id + " has " + list.size() + " entries, over the " + MAX_ENTRIES + " limit");
        }
        for (int i = 0; i < list.size(); i++) {
            CompoundTag et = list.getCompoundOrEmpty(i);
            int entryId = et.getIntOr("id", r.nextEntryId);
            r.nextEntryId = Math.max(r.nextEntryId, entryId + 1);
            SlotAddress origin = et.read("origin", SlotAddress.CODEC).orElse(SlotAddress.UNKNOWN);
            Optional<Tag> opaque = Optional.ofNullable(et.get("opaque"));
            if (opaque.isPresent()) {
                r.entries.add(new CustodyEntry(entryId, origin, upgrade(fixer, opaque.get(), dataVersion), et.getStringOr("error", "undecodable")));
                continue;
            }
            Tag item = et.get("item");
            if (item == null) {
                continue;
            }
            item = upgrade(fixer, item, dataVersion);
            DataResult<ItemStack> decoded = ItemStack.CODEC.parse(ops, item);
            Optional<ItemStack> stack = decoded.result();
            if (stack.isPresent() && !stack.get().isEmpty()) {
                r.entries.add(new CustodyEntry(entryId, origin, stack.get()));
            } else {
                String error = decoded.error().map(DataResult.Error::message).orElse("empty stack");
                r.entries.add(new CustodyEntry(entryId, origin, item.copy(), error));
            }
        }
        return r;
    }

    private static int dataVersion() {
        return SharedConstants.getCurrentVersion().dataVersion().version();
    }

    /** Brings item data saved by an older Minecraft up to date; a no-op for current or newer data. */
    private static Tag upgrade(DataFixer fixer, Tag item, int fromVersion) {
        return fixer.update(References.ITEM_STACK, new Dynamic<>(NbtOps.INSTANCE, item), fromVersion, dataVersion()).getValue();
    }

    private static ResourceKey<Level> dimension(String id) {
        Identifier parsed = Identifier.tryParse(id);
        return ResourceKey.create(Registries.DIMENSION, parsed == null ? Level.OVERWORLD.identifier() : parsed);
    }

    private static <E extends Enum<E>> E parse(Class<E> type, String name, E fallback) {
        try {
            return Enum.valueOf(type, name);
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }
}
