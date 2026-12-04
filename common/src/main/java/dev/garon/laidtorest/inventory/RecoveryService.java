package dev.garon.laidtorest.inventory;

import dev.garon.laidtorest.LaidToRest;
import dev.garon.laidtorest.config.LaidToRestConfig;
import dev.garon.laidtorest.mixin.LivingEntityInvoker;
import dev.garon.laidtorest.storage.CorpseRecord;
import dev.garon.laidtorest.storage.CorpseStore;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.scores.PlayerTeam;

/** The single mutation boundary for corpse custody: every withdrawal ends up here, one record at a time. */
public final class RecoveryService {
    private static final List<InventoryProvider> PROVIDERS = new CopyOnWriteArrayList<>(List.of(new VanillaProvider()));
    private static final Set<UUID> MUTATING = new HashSet<>();

    private RecoveryService() {
    }

    /** Providers restore in registration order after vanilla, so slot-granting gear is worn before accessories go back. */
    public static void registerProvider(InventoryProvider provider) {
        PROVIDERS.add(provider);
    }

    public static List<InventoryProvider> providers() {
        return PROVIDERS;
    }

    /** Owner, team or public policy, plus operator override. Checked on every mutation, not just on open. */
    public static boolean mayAccess(ServerPlayer player, CorpseRecord record) {
        if (player.getUUID().equals(record.owner)) {
            return true;
        }
        LaidToRestConfig config = LaidToRest.config();
        if (config.operatorAccess() && player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)) {
            return true;
        }
        return switch (config.access()) {
            case OWNER -> false;
            case PUBLIC -> true;
            case TEAM -> {
                PlayerTeam team = player.getTeam();
                yield team != null && team.getPlayers().contains(record.ownerName);
            }
        };
    }

    /** Fills empty original slots first, then ordinary inventory; never replaces current gear; overflow stays. */
    public static RecoveryResult recover(ServerPlayer player, CorpseRecord record) {
        if (!player.isAlive() || !record.isActive() || !mayAccess(player, record) || !MUTATING.add(record.id)) {
            return RecoveryResult.REFUSED;
        }
        try {
            return recoverLocked(player, record);
        } finally {
            MUTATING.remove(record.id);
        }
    }

    private static RecoveryResult recoverLocked(ServerPlayer player, CorpseRecord record) {
        int moved = 0;
        boolean keptGear = false;
        boolean changed = false;
        List<CustodyEntry> pending = new ArrayList<>();
        for (CustodyEntry e : record.entries()) {
            if (!e.isLocked() && !e.stack().isEmpty()) {
                pending.add(e);
            }
        }

        for (InventoryProvider provider : PROVIDERS) {
            boolean placed;
            do {
                placed = false;
                for (CustodyEntry e : pending) {
                    if (e.stack().isEmpty() || !providerOwns(provider, e.origin())) {
                        continue;
                    }
                    int accepted = provider.restoreToOrigin(player, e.origin(), e.stack());
                    if (accepted > 0) {
                        boolean whole = accepted == e.stack().getCount();
                        e.debit(Math.min(accepted, e.stack().getCount()));
                        changed = true;
                        placed = true;
                        if (whole) {
                            moved++;
                        }
                    } else if (e.origin().equipmentSlot() != null) {
                        keptGear = true;
                    }
                }
                if (placed) {
                    // Applies slot modifiers from what was just placed now instead of next tick, then retries newly granted slots.
                    ((LivingEntityInvoker) player).laidtorest$detectEquipmentUpdates();
                }
            } while (placed);
        }

        for (CustodyEntry e : pending) {
            if (e.stack().isEmpty()) {
                continue;
            }
            int accepted = insertIntoInventory(player, e.stack());
            if (accepted > 0) {
                boolean whole = accepted == e.stack().getCount();
                e.debit(accepted);
                changed = true;
                if (whole) {
                    moved++;
                }
            }
        }

        if (changed) {
            afterMutation(player, record);
        }
        int locked = 0;
        for (CustodyEntry e : record.entries()) {
            if (e.isLocked()) {
                locked++;
            }
        }
        return new RecoveryResult(moved, record.outstandingStacks(), locked, keptGear && moved > 0, false);
    }

    /** Debits exactly what a menu slot handed to the player after vanilla click handling moved it. */
    public static void debitWithdrawn(ServerPlayer player, CorpseRecord record, int entryId, int amount) {
        CustodyEntry e = record.entry(entryId);
        if (e == null || amount <= 0) {
            return;
        }
        e.debit(Math.min(amount, e.stack().getCount()));
        afterMutation(player, record);
    }

    private static void afterMutation(ServerPlayer player, CorpseRecord record) {
        player.getInventory().setChanged();
        player.containerMenu.broadcastChanges();
        if (!record.hasOutstanding()) {
            record.compactEntries();
            record.lifecycle = CorpseRecord.Lifecycle.RECOVERED;
            record.recoveredEpochMillis = System.currentTimeMillis();
        }
        CorpseStore.get(player.level().getServer()).commit(record);
    }

    private static boolean providerOwns(InventoryProvider provider, SlotAddress origin) {
        return provider.id().equals(origin.provider());
    }

    /** Ordinary inventory insertion; returns the quantity the inventory actually accepted. */
    private static int insertIntoInventory(ServerPlayer player, ItemStack stack) {
        ItemStack copy = stack.copy();
        int before = copy.getCount();
        player.getInventory().add(copy);
        return before - copy.getCount();
    }

    public static boolean isMutating(UUID corpseId) {
        return MUTATING.contains(corpseId);
    }
}
