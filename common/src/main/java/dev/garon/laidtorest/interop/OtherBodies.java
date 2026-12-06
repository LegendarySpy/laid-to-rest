package dev.garon.laidtorest.interop;

import dev.garon.laidtorest.LaidToRest;
import dev.garon.laidtorest.death.DeathCapture;
import dev.garon.laidtorest.inventory.SlotAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.IntFunction;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.Util;
import net.minecraft.world.Clearable;
import net.minecraft.world.ItemStackWithSlot;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.Level;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Bodies left by other corpse mods, read from their saved data so none of their classes are needed. */
public final class OtherBodies {
    // Corpse and GraveStone (both by henkelmax) save the same corelib "Death" compound.
    private static final Identifier CORPSE = Identifier.fromNamespaceAndPath("corpse", "corpse");
    private static final Identifier GRAVESTONE = Identifier.fromNamespaceAndPath("gravestone", "gravestone");
    private static final String CURIO_SLOT = "corpsecurioscompat:curio_slot_data";
    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD};
    // Saved entities can be read off the server thread.
    private static final Queue<Runnable> LATER = new ConcurrentLinkedQueue<>();

    public record Item(SlotAddress origin, ItemStack stack) {
    }

    public record Body(UUID id, UUID owner, String ownerName, Component message, Vec3 pos, List<Item> items) {
    }

    private record Found(Body body, long timestamp, Runnable remove) {
    }

    private OtherBodies() {
    }

    /** Runs on the next server tick, outside chunk loading. */
    public static void later(Runnable task) {
        LATER.add(task);
    }

    public static void tick() {
        for (int n = LATER.size(); n > 0; n--) {
            LATER.remove().run();
        }
    }

    public static void clear() {
        LATER.clear();
    }

    public static void onEntityLoad(ServerLevel level, Entity entity) {
        if (LaidToRest.config().replaceOtherCorpseMods() && isCorpse(entity)) {
            UUID id = entity.getUUID();
            later(() -> {
                Entity loaded = level.getEntity(id);
                if (loaded != null) {
                    adopt(level, read(level, loaded));
                }
            });
        }
    }

    /** A saved Corpse body with Corpse removed: Minecraft skips it right after this, so its items are only readable now. */
    public static void onSavedEntity(Level level, ValueInput input) {
        if (level instanceof ServerLevel server && LaidToRest.config().replaceOtherCorpseMods() && CORPSE.toString().equals(input.getStringOr("id", ""))
            && !BuiltInRegistries.ENTITY_TYPE.containsKey(CORPSE)) {
            input.read("UUID", UUIDUtil.CODEC).ifPresent(uuid -> {
                Found found = readDeath(server, "corpse:" + uuid, input.read("Death", CompoundTag.CODEC).orElseGet(CompoundTag::new),
                    input.read("Pos", Vec3.CODEC).orElse(Vec3.ZERO), () -> { }, true);
                later(() -> {
                    if (found != null && !found.body.items().isEmpty() && !DeathCapture.adopt(server, found.body, false)) {
                        LaidToRest.LOG.error("Could not keep the Corpse body of {} at {}; its items are lost", found.body.ownerName(), BlockPos.containing(found.body.pos()));
                    }
                });
            });
        }
    }

    public static void onBlockEntityLoad(ServerLevel level, BlockEntity blockEntity) {
        if (LaidToRest.config().replaceOtherCorpseMods() && isGravestone(blockEntity)) {
            BlockPos pos = blockEntity.getBlockPos();
            later(() -> {
                BlockEntity loaded = level.getBlockEntity(pos);
                if (loaded != null && isGravestone(loaded)) {
                    adopt(level, read(level, loaded));
                }
            });
        }
    }

    /** Swaps what another corpse mod made for the death that just happened into this death's body through {@code keep}. */
    public static void takeFromDeath(ServerPlayer player, Vec3 pos, long sinceMillis, Predicate<List<Item>> keep) {
        ServerLevel level = player.level();
        List<Found> found = new ArrayList<>();
        double y = Math.max(pos.y, level.getMinY());
        AABB area = new AABB(pos.x - 2, y - 2, pos.z - 2, pos.x + 2, y + 2, pos.z + 2);
        for (Entity entity : level.getEntities((Entity) null, area, OtherBodies::isCorpse)) {
            add(found, read(level, entity));
        }
        for (BlockEntity blockEntity : level.getChunkAt(BlockPos.containing(pos)).getBlockEntities().values()) {
            if (isGravestone(blockEntity)) {
                add(found, read(level, blockEntity));
            }
        }
        for (Found f : found) {
            if (f.body.owner().equals(player.getUUID()) && f.timestamp >= sinceMillis) {
                if (f.body.items().isEmpty() || keep.test(f.body.items())) {
                    f.remove.run();
                }
            }
        }
    }

    /** Removes a foreign body once ours has taken its place; it stays untouched if ours can't be made. */
    public static void replace(ServerLevel level, Body body, Runnable remove) {
        if (DeathCapture.adopt(level, body, true)) {
            remove.run();
        }
    }

    /** The same foreign body always maps to the same id, so adopting it twice can be told apart from adopting two. */
    public static UUID id(String key) {
        return UUID.nameUUIDFromBytes(("laidtorest:other:" + key).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private static void adopt(ServerLevel level, @Nullable Found found) {
        if (found != null && !found.body.items().isEmpty()) {
            replace(level, found.body, found.remove);
        }
    }

    private static boolean isCorpse(Entity entity) {
        return CORPSE.equals(EntityType.getKey(entity.getType()));
    }

    private static boolean isGravestone(BlockEntity blockEntity) {
        return GRAVESTONE.equals(BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(blockEntity.getType()));
    }

    private static void add(List<Found> found, @Nullable Found f) {
        if (f != null) {
            found.add(f);
        }
    }

    private static @Nullable Found read(ServerLevel level, Entity entity) {
        try (ProblemReporter.ScopedCollector reporter = new ProblemReporter.ScopedCollector(entity.problemPath(), LaidToRest.LOG)) {
            TagValueOutput out = TagValueOutput.createWithContext(reporter, level.registryAccess());
            entity.saveWithoutId(out);
            // setRemoved skips Corpse's remove(), which would drop the items again.
            return readDeath(level, "corpse:" + entity.getUUID(), out.buildResult().getCompoundOrEmpty("Death"), entity.position(),
                () -> entity.setRemoved(Entity.RemovalReason.DISCARDED), false);
        }
    }

    private static @Nullable Found read(ServerLevel level, BlockEntity blockEntity) {
        BlockPos pos = blockEntity.getBlockPos();
        return readDeath(level, "gravestone:" + level.dimension() + pos, blockEntity.saveWithoutMetadata(level.registryAccess()).getCompoundOrEmpty("Death"), Vec3.atBottomCenterOf(pos), () -> {
            if (blockEntity instanceof Clearable clearable) {
                clearable.clearContent();
            }
            level.removeBlock(pos, false);
        }, false);
    }

    /** {@code skipUnreadable} only when the foreign body is already gone, since any item left out is lost. */
    private static @Nullable Found readDeath(ServerLevel level, String key, CompoundTag death, Vec3 pos, Runnable remove, boolean skipUnreadable) {
        UUID owner = death.read("PlayerUuid", UUIDUtil.CODEC).orElse(Util.NIL_UUID);
        if (owner.equals(Util.NIL_UUID)) {
            return null;
        }
        RegistryOps<Tag> ops = level.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        List<Item> items = new ArrayList<>();
        try {
            slots(death, "MainInventory", ops, SlotAddress::inventory, items, skipUnreadable);
            slots(death, "ArmorInventory", ops, i -> i < ARMOR.length ? SlotAddress.equipment(ARMOR[i]) : SlotAddress.UNKNOWN, items, skipUnreadable);
            slots(death, "OffHandInventory", ops, i -> SlotAddress.equipment(EquipmentSlot.OFFHAND), items, skipUnreadable);
            slots(death, "Items", ops, i -> SlotAddress.UNKNOWN, items, skipUnreadable);
        } catch (IllegalStateException e) {
            LaidToRest.LOG.warn("Leaving a body from another corpse mod at {} with items that can't be read", BlockPos.containing(pos), e);
            return null;
        }
        String name = death.getStringOr("PlayerName", "");
        return new Found(new Body(id(key + ":" + owner + ":" + death.getLongOr("Timestamp", 0L)), owner, name, Component.translatable("death.attack.generic", name), pos, items), death.getLongOr("Timestamp", 0L), remove);
    }

    private static void slots(CompoundTag death, String key, RegistryOps<Tag> ops, IntFunction<SlotAddress> origin, List<Item> out, boolean skipUnreadable) {
        for (Tag tag : death.getListOrEmpty(key)) {
            if (tag instanceof CompoundTag item) {
                SlotAddress curio = curioSlot(item);
                ItemStackWithSlot.CODEC.parse(ops, withoutRemovedComponents(item)).ifSuccess(parsed -> out.add(new Item(curio != null ? curio : origin.apply(parsed.slot()), parsed.stack()))).ifError(error -> {
                    if (!skipUnreadable) {
                        throw new IllegalStateException(error.message());
                    }
                    LaidToRest.LOG.warn("Dropping an item from another corpse mod that can't be read: {} ({})", item.getStringOr("id", ""), error.message());
                });
            }
        }
    }

    /** The curio slot Corpse Curios Compat saved on an item worn there. */
    private static @Nullable SlotAddress curioSlot(CompoundTag item) {
        CompoundTag slot = item.getCompoundOrEmpty("components").getCompoundOrEmpty(CURIO_SLOT);
        return slot.contains("slotType") ? new SlotAddress("curios", slot.getStringOr("slotType", ""), slot.getIntOr("slotIndex", 0), slot.getBooleanOr("isCosmetic", false)) : null;
    }

    /** Drops data left by mods that are no longer installed, which would otherwise make the whole item unreadable. */
    private static CompoundTag withoutRemovedComponents(CompoundTag item) {
        CompoundTag copy = item.copy();
        CompoundTag components = copy.getCompoundOrEmpty("components");
        for (String key : List.copyOf(components.keySet())) {
            Identifier id = Identifier.tryParse(key.startsWith("!") ? key.substring(1) : key);
            if (id == null || !BuiltInRegistries.DATA_COMPONENT_TYPE.containsKey(id)) {
                components.remove(key);
            }
        }
        return copy;
    }
}
