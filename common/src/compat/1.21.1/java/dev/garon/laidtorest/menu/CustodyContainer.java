package dev.garon.laidtorest.menu;

import dev.garon.laidtorest.LaidToRest;
import dev.garon.laidtorest.inventory.CustodyEntry;
import dev.garon.laidtorest.inventory.RecoveryService;
import dev.garon.laidtorest.inventory.SlotAddress;
import dev.garon.laidtorest.storage.CorpseRecord;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Withdrawal-only view of a record: reads are copies and every decrease is debited, so clicks can't duplicate items. */
public final class CustodyContainer implements Container {
    public static final EquipmentSlot[] STRIP = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.OFFHAND};
    public static final int GRID = 36;
    private static final int HOTBAR_SIZE = 9;
    public static final int SIZE = STRIP.length + GRID;

    private final CorpseRecord record;
    private final ServerPlayer viewer;
    private final int[] slotToEntry = new int[SIZE];
    private int page;
    private int pageCount = 1;

    public CustodyContainer(CorpseRecord record, ServerPlayer viewer) {
        this.record = record;
        this.viewer = viewer;
        relayout();
    }

    public CorpseRecord record() {
        return record;
    }

    public int page() {
        return page;
    }

    public int pageCount() {
        return pageCount;
    }

    public void setPage(int newPage) {
        page = Math.clamp(newPage, 0, pageCount() - 1);
        relayout();
    }

    private void relayout() {
        List<CustodyEntry> entries = record.entries();
        List<SlotAddress> origins = entries.stream().map(CustodyEntry::origin).toList();
        pageCount = arrange(origins, page, slotToEntry);
        if (page >= pageCount) {
            page = pageCount - 1;
            arrange(origins, page, slotToEntry);
        }
        for (int i = 0; i < SIZE; i++) {
            if (slotToEntry[i] >= 0) {
                slotToEntry[i] = entries.get(slotToEntry[i]).id();
            }
        }
    }

    /**
     * Fills {@code out} with indexes into {@code origins} shown on {@code page}, or -1, and returns the page count.
     * Page 0 mirrors the player's inventory; stacks without a vanilla slot continue on later pages.
     */
    public static int arrange(List<SlotAddress> origins, int page, int[] out) {
        Arrays.fill(out, -1);
        List<Integer> overflow = new ArrayList<>();
        for (int i = 0; i < origins.size(); i++) {
            int slot = homeSlot(origins.get(i));
            if (slot >= 0 && out[slot] == -1) {
                out[slot] = i;
            } else {
                overflow.add(i);
            }
        }
        if (page > 0) {
            Arrays.fill(out, -1);
            int start = (page - 1) * GRID;
            for (int i = 0; i < GRID && start + i < overflow.size(); i++) {
                out[STRIP.length + i] = overflow.get(start + i);
            }
        }
        return 1 + (overflow.size() + GRID - 1) / GRID;
    }

    private static int homeSlot(SlotAddress origin) {
        EquipmentSlot equip = origin.equipmentSlot();
        if (equip != null) {
            for (int i = 0; i < STRIP.length; i++) {
                if (STRIP[i] == equip) {
                    return i;
                }
            }
            return -1;
        }
        if (origin.isVanilla() && SlotAddress.GROUP_INVENTORY.equals(origin.group())) {
            int idx = origin.index();
            if (idx >= HOTBAR_SIZE && idx < Inventory.INVENTORY_SIZE) {
                return STRIP.length + idx - HOTBAR_SIZE;
            }
            if (idx >= 0 && idx < HOTBAR_SIZE) {
                return STRIP.length + 27 + idx;
            }
        }
        return -1;
    }

    private CustodyEntry entryAt(int slot) {
        if (slot < 0 || slot >= SIZE || slotToEntry[slot] < 0) {
            return null;
        }
        return record.entry(slotToEntry[slot]);
    }

    public boolean isLocked(int slot) {
        CustodyEntry e = entryAt(slot);
        return e != null && e.isLocked();
    }

    @Override
    public int getContainerSize() {
        return SIZE;
    }

    @Override
    public boolean isEmpty() {
        for (int i = 0; i < SIZE; i++) {
            if (!getItem(i).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    @Override
    public ItemStack getItem(int slot) {
        CustodyEntry e = entryAt(slot);
        return e == null || e.isLocked() ? ItemStack.EMPTY : e.stack().copy();
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        CustodyEntry e = entryAt(slot);
        if (e == null || e.isLocked() || e.stack().isEmpty() || amount <= 0 || !mayMutate()) {
            return ItemStack.EMPTY;
        }
        int n = Math.min(amount, e.stack().getCount());
        ItemStack out = e.stack().copyWithCount(n);
        RecoveryService.debitWithdrawn(viewer, record, e.id(), n);
        return out;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        CustodyEntry e = entryAt(slot);
        return e == null ? ItemStack.EMPTY : removeItem(slot, e.stack().getCount());
    }

    /** Only decreases are honored; anything else would be a deposit, which bodies don't accept. */
    @Override
    public void setItem(int slot, ItemStack stack) {
        CustodyEntry e = entryAt(slot);
        if (e == null || e.isLocked() || e.stack().isEmpty()) {
            if (!stack.isEmpty()) {
                LaidToRest.LOG.warn("Refused deposit into corpse {} slot {}", record.id, slot);
            }
            return;
        }
        if (stack.isEmpty()) {
            removeItem(slot, e.stack().getCount());
        } else if (ItemStack.isSameItemSameComponents(stack, e.stack()) && stack.getCount() < e.stack().getCount()) {
            removeItem(slot, e.stack().getCount() - stack.getCount());
        } else if (!ItemStack.matches(stack, e.stack())) {
            LaidToRest.LOG.warn("Refused replacement in corpse {} slot {}", record.id, slot);
        }
    }

    private boolean mayMutate() {
        return record.isActive() && viewer.isAlive() && RecoveryService.mayAccess(viewer, record) && !RecoveryService.isMutating(record.id);
    }

    @Override
    public void setChanged() {
    }

    @Override
    public boolean stillValid(Player player) {
        return player == viewer && record.isActive() && RecoveryService.mayAccess(viewer, record);
    }

    @Override
    public void clearContent() {
        // Bodies are never cleared through the container interface.
    }
}
