package dev.garon.laidtorest.fabric;

import dev.garon.laidtorest.inventory.InventoryProvider;
import dev.garon.laidtorest.inventory.SlotAddress;
import eu.pb4.trinkets.api.TrinketAttachment;
import eu.pb4.trinkets.api.TrinketInventory;
import eu.pb4.trinkets.api.TrinketSlotAccess;
import eu.pb4.trinkets.api.TrinketSlotUtils;
import eu.pb4.trinkets.api.TrinketsApi;
import java.util.Map;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** Trinkets Updated slots. Only loaded when that mod is present. */
final class TrinketsProvider implements InventoryProvider {
    static final String ID = "trinkets";

    @Override
    public String id() {
        return ID;
    }

    @Override
    public void snapshot(ServerPlayer player, Map<ItemStack, SlotAddress> provenance) {
        for (Map.Entry<String, TrinketInventory> entry : TrinketsApi.getAttachment(player).getInventories().entrySet()) {
            TrinketInventory inv = entry.getValue();
            for (int i = 0; i < inv.getContainerSize(); i++) {
                record(provenance, inv.getItem(i), entry.getKey(), i, false);
                if (inv.hasCosmeticItems()) {
                    record(provenance, inv.getCosmeticItem(i), entry.getKey(), i, true);
                }
            }
        }
    }

    private static void record(Map<ItemStack, SlotAddress> provenance, ItemStack stack, String slot, int index, boolean cosmetic) {
        if (!stack.isEmpty()) {
            provenance.put(stack, new SlotAddress(ID, slot, index, cosmetic));
        }
    }

    /** Trinkets Updated drops cosmetic stacks without emptying their slot, so respawning would copy them back. */
    @Override
    public void claimed(ServerPlayer player, SlotAddress origin, ItemStack stack) {
        TrinketSlotAccess access = TrinketsApi.getAttachment(player).getSlotAccess(origin.group(), origin.index(), origin.cosmetic());
        if (access != null && access.get() == stack) {
            access.set(ItemStack.EMPTY);
        }
    }

    @Override
    public int restoreToOrigin(ServerPlayer player, SlotAddress origin, ItemStack stack) {
        TrinketAttachment attachment = TrinketsApi.getAttachment(player);
        TrinketSlotAccess access = attachment.getSlotAccess(origin.group(), origin.index(), origin.cosmetic());
        if (access == null || !access.isValid() || !access.get().isEmpty()) {
            return 0;
        }
        ItemStack placed = stack.copyWithCount(Math.min(stack.getCount(), access.maxStackSize(stack)));
        if (!origin.cosmetic() && !TrinketSlotUtils.mayPlace(access, placed)) {
            return 0;
        }
        return access.set(placed) ? placed.getCount() : 0;
    }
}
