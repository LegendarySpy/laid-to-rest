package dev.garon.laidtorest.fabric;

import com.google.common.collect.HashMultimap;
import com.google.common.collect.Multimap;
import dev.emi.trinkets.TrinketModifiers;
import dev.emi.trinkets.TrinketSlot;
import dev.emi.trinkets.api.SlotAttributes;
import dev.emi.trinkets.api.SlotReference;
import dev.emi.trinkets.api.TrinketComponent;
import dev.emi.trinkets.api.TrinketInventory;
import dev.emi.trinkets.api.TrinketsApi;
import dev.garon.laidtorest.inventory.InventoryProvider;
import dev.garon.laidtorest.inventory.SlotAddress;
import java.util.Map;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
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
        TrinketComponent component = TrinketsApi.getTrinketComponent(player).orElse(null);
        String[] id = origin.group().split("/", 2);
        Map<String, TrinketInventory> group = component == null ? null : component.getInventory().get(id[0]);
        TrinketInventory inv = group == null || id.length < 2 ? null : group.get(id[1]);
        int index = origin.index();
        if (inv == null || index < 0 || index >= inv.getContainerSize() || !inv.getItem(index).isEmpty()) {
            return 0;
        }
        ItemStack placed = stack.copyWithCount(Math.min(stack.getCount(), inv.getMaxStackSize(stack)));
        SlotReference ref = new SlotReference(inv, index);
        if (!TrinketSlot.canInsert(placed, ref, player)) {
            return 0;
        }
        inv.setItem(index, placed);
        // Slots this trinket grants; Trinkets itself only adds them on its next tick.
        Multimap<String, AttributeModifier> slots = HashMultimap.create();
        TrinketModifiers.get(placed, ref, player).forEach((attribute, modifier) -> {
            if (attribute.value() instanceof SlotAttributes.SlotEntityAttribute slot) {
                slots.put(slot.slot, modifier);
            }
        });
        component.addTemporaryModifiers(slots);
        return placed.getCount();
    }
}
