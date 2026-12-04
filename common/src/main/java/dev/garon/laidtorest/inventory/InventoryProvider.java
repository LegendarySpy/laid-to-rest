package dev.garon.laidtorest.inventory;

import java.util.Map;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** A custody domain (vanilla inventory or an accessory API): records where stacks lived and puts them back. */
public interface InventoryProvider {
    String id();

    /** Records original slots for stacks currently held, keyed by stack identity, before death drops them. */
    void snapshot(ServerPlayer player, Map<ItemStack, SlotAddress> provenance);

    /**
     * Places a copy into the empty original slot if valid; returns the quantity accepted. Recovery runs equipment updates
     * after each pass, so slots the item grants only on the accessory mod's own tick must be added here.
     */
    int restoreToOrigin(ServerPlayer player, SlotAddress origin, ItemStack stack);

    /** Called once a corpse holds a death drop from this provider; clears the origin slot if it still holds that stack. */
    default void claimed(ServerPlayer player, SlotAddress origin, ItemStack stack) {
    }
}
