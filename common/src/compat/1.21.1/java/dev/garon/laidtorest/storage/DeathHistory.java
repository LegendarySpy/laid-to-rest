package dev.garon.laidtorest.storage;

import dev.garon.laidtorest.LaidToRest;
import dev.garon.laidtorest.corpse.SceneCause;
import dev.garon.laidtorest.inventory.CustodyEntry;
import dev.garon.laidtorest.inventory.SlotAddress;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Each player's recent deaths and what they died with, kept after their bodies are emptied. One file per player. */
public final class DeathHistory {
    public static final int MAX_DEATHS = 20;

    public record Item(int entryId, SlotAddress origin, ItemStack stack) {
    }

    /** {@code unreadable} keeps saved items that no longer decode, such as ones from a removed mod, so saving doesn't erase them. */
    public record Death(UUID corpseId, long epochMillis, Component message, SceneCause cause, ResourceKey<Level> dimension, BlockPos pos,
                        List<Item> items, List<CompoundTag> unreadable) {
    }

    private final Path dir;
    private final HolderLookup.Provider registries;

    DeathHistory(Path dir, HolderLookup.Provider registries) {
        this.dir = dir;
        this.registries = registries;
    }

    /** Newest first. */
    public List<Death> of(UUID player) {
        return List.copyOf(load(player));
    }

    /** Adds the death, or the items that joined it since it was last seen; withdrawals never change history. */
    public void update(CorpseRecord record) {
        List<Death> deaths = load(record.owner);
        int index = -1;
        for (int i = 0; i < deaths.size(); i++) {
            if (deaths.get(i).corpseId().equals(record.id)) {
                index = i;
                break;
            }
        }
        Death old = index >= 0 ? deaths.get(index) : null;
        List<Item> items = old != null ? new ArrayList<>(old.items()) : new ArrayList<>();
        boolean added = false;
        for (CustodyEntry e : record.entries()) {
            if (e.isLocked() || e.stack().isEmpty() || items.stream().anyMatch(i -> i.entryId() == e.id())) {
                continue;
            }
            items.add(new Item(e.id(), e.origin(), e.stack().copy()));
            added = true;
        }
        if (old != null && !added) {
            return;
        }
        Death death = new Death(record.id, record.deathEpochMillis, record.deathMessage, record.cause, record.deathDimension,
            BlockPos.containing(record.deathPos), List.copyOf(items), old != null ? old.unreadable() : List.of());
        if (old != null) {
            deaths.set(index, death);
        } else {
            deaths.add(0, death);
            deaths.sort((a, b) -> Long.compare(b.epochMillis(), a.epochMillis()));
            while (deaths.size() > MAX_DEATHS) {
                deaths.remove(deaths.size() - 1);
            }
        }
        save(record.owner, deaths);
    }

    private Path file(UUID player) {
        return dir.resolve(player + ".dat");
    }

    private void save(UUID player, List<Death> deaths) {
        RegistryOps<Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
        CompoundTag root = new CompoundTag();
        root.putInt("data_version", SharedConstants.getCurrentVersion().getDataVersion().getVersion());
        ListTag list = new ListTag();
        for (Death d : deaths) {
            CompoundTag t = new CompoundTag();
            CorpseRecord.store(t, "id", UUIDUtil.CODEC, NbtOps.INSTANCE, d.corpseId());
            t.putLong("epoch_millis", d.epochMillis());
            CorpseRecord.store(t, "message", ComponentSerialization.CODEC, ops, d.message());
            t.putString("cause", d.cause().name());
            t.putString("dimension", d.dimension().location().toString());
            CorpseRecord.store(t, "pos", BlockPos.CODEC, NbtOps.INSTANCE, d.pos());
            ListTag items = new ListTag();
            for (Item item : d.items()) {
                CompoundTag it = new CompoundTag();
                it.putInt("entry", item.entryId());
                CorpseRecord.store(it, "origin", SlotAddress.CODEC, NbtOps.INSTANCE, item.origin());
                CorpseRecord.store(it, "item", ItemStack.CODEC, ops, item.stack());
                items.add(it);
            }
            d.unreadable().forEach(raw -> items.add(raw.copy()));
            t.put("items", items);
            list.add(t);
        }
        root.put("deaths", list);
        try {
            CorpseStore.writeNbt(root, dir, file(player));
        } catch (IOException | RuntimeException e) {
            LaidToRest.LOG.error("Failed to save death history for {}", player, e);
        }
    }

    private List<Death> load(UUID player) {
        List<Death> deaths = new ArrayList<>();
        Path f = file(player);
        if (!Files.isRegularFile(f)) {
            return deaths;
        }
        CompoundTag root;
        try {
            root = NbtIo.readCompressed(f, NbtAccounter.unlimitedHeap());
        } catch (IOException | RuntimeException e) {
            LaidToRest.LOG.error("Could not read death history {}; moving it aside", f, e);
            try {
                Files.move(f, f.resolveSibling(f.getFileName() + ".bad"), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException moveError) {
                LaidToRest.LOG.error("Could not move {} aside", f, moveError);
            }
            return deaths;
        }
        RegistryOps<Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
        ListTag list = root.getList("deaths", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag t = list.getCompound(i);
            UUID id = CorpseRecord.read(t, "id", UUIDUtil.CODEC, NbtOps.INSTANCE).orElse(null);
            if (id == null) {
                continue;
            }
            List<Item> items = new ArrayList<>();
            List<CompoundTag> unreadable = new ArrayList<>();
            ListTag itemList = t.getList("items", Tag.TAG_COMPOUND);
            for (int j = 0; j < itemList.size(); j++) {
                CompoundTag it = itemList.getCompound(j);
                Tag raw = it.get("item");
                if (raw == null) {
                    continue;
                }
                ItemStack stack = ItemStack.CODEC.parse(ops, raw).result().orElse(ItemStack.EMPTY);
                if (stack.isEmpty()) {
                    unreadable.add(it.copy());
                    continue;
                }
                items.add(new Item(CorpseRecord.intOr(it, "entry", -1),
                    CorpseRecord.read(it, "origin", SlotAddress.CODEC, NbtOps.INSTANCE).orElse(SlotAddress.UNKNOWN), stack));
            }
            deaths.add(new Death(id, CorpseRecord.longOr(t, "epoch_millis", 0L),
                CorpseRecord.read(t, "message", ComponentSerialization.CODEC, ops).orElse(Component.empty()),
                CorpseRecord.parse(SceneCause.class, CorpseRecord.stringOr(t, "cause", ""), SceneCause.GENERIC),
                CorpseRecord.dimension(CorpseRecord.stringOr(t, "dimension", "minecraft:overworld")),
                CorpseRecord.read(t, "pos", BlockPos.CODEC, NbtOps.INSTANCE).orElse(BlockPos.ZERO), List.copyOf(items), List.copyOf(unreadable)));
        }
        return deaths;
    }
}
