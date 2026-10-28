package dev.garon.laidtorest.inventory;

import java.util.Map;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** A custody domain (vanilla inventory or an accessory API): records where stacks lived and puts them back. */
public interface InventoryProvider {
    String id();

    /** Records original slots for stacks currently held, keyed by stack identity, before death drops them. */
    void snapshot(ServerPlayer player, Map<ItemStack, SlotAddress> provenance);

    /** Restore priority; lower runs first. Slot-granting providers should run before dependents. */
    default int priority() {
        return 100;
    }

    /** Places a copy into the empty original slot if valid; returns the quantity accepted. */
    int restoreToOrigin(ServerPlayer player, SlotAddress origin, ItemStack stack);
}
