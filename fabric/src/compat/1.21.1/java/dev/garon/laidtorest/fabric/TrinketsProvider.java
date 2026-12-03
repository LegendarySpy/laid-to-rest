package dev.garon.laidtorest.fabric;

import dev.emi.trinkets.TrinketSlot;
import dev.emi.trinkets.api.SlotReference;
import dev.emi.trinkets.api.TrinketInventory;
import dev.emi.trinkets.api.TrinketsApi;
import dev.garon.laidtorest.inventory.InventoryProvider;
import dev.garon.laidtorest.inventory.SlotAddress;
import java.util.Map;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** Trinkets slots. Only loaded when that mod is present. */
final class TrinketsProvider implements InventoryProvider {
    static final String ID = "trinkets";

    @Override
    public String id() {
        return ID;
    }

    @Override
    public void snapshot(ServerPlayer player, Map<ItemStack, SlotAddress> provenance) {
        TrinketsApi.getTrinketComponent(player).ifPresent(component -> {
            for (Map<String, TrinketInventory> group : component.getInventory().values()) {
                for (TrinketInventory inv : group.values()) {
                    for (int i = 0; i < inv.getContainerSize(); i++) {
                        ItemStack stack = inv.getItem(i);
                        if (!stack.isEmpty()) {
                            provenance.put(stack, new SlotAddress(ID, inv.getSlotType().getId(), i, false));
                        }
                    }
                }
            }
        });
    }

    @Override
    public int restoreToOrigin(ServerPlayer player, SlotAddress origin, ItemStack stack) {
        TrinketInventory inv = TrinketsApi.getTrinketComponent(player)
            .map(component -> {
                String[] id = origin.group().split("/", 2);
                Map<String, TrinketInventory> group = component.getInventory().get(id[0]);
                return group == null || id.length < 2 ? null : group.get(id[1]);
            })
            .orElse(null);
        int index = origin.index();
        if (inv == null || index < 0 || index >= inv.getContainerSize() || !inv.getItem(index).isEmpty()) {
            return 0;
        }
        ItemStack placed = stack.copyWithCount(Math.min(stack.getCount(), inv.getMaxStackSize(stack)));
        if (!TrinketSlot.canInsert(placed, new SlotReference(inv, index), player)) {
            return 0;
        }
        inv.setItem(index, placed);
        return placed.getCount();
    }
}
