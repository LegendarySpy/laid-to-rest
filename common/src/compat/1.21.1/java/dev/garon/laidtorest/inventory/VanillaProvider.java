package dev.garon.laidtorest.inventory;

import java.util.Map;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

public final class VanillaProvider implements InventoryProvider {
    private static final EquipmentSlot[] EQUIPMENT = {
        EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.OFFHAND
    };

    @Override
    public String id() {
        return SlotAddress.VANILLA;
    }

    @Override
    public void snapshot(ServerPlayer player, Map<ItemStack, SlotAddress> provenance) {
        Inventory inv = player.getInventory();
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
            ItemStack stack = inv.getItem(i);
            if (!stack.isEmpty()) {
                provenance.put(stack, SlotAddress.inventory(i));
            }
        }
        for (EquipmentSlot slot : EQUIPMENT) {
            ItemStack stack = player.getItemBySlot(slot);
            if (!stack.isEmpty()) {
                provenance.put(stack, SlotAddress.equipment(slot));
            }
        }
    }

    @Override
    public int priority() {
        return 200;
    }

    @Override
    public int restoreToOrigin(ServerPlayer player, SlotAddress origin, ItemStack stack) {
        Inventory inv = player.getInventory();
        EquipmentSlot equip = origin.equipmentSlot();
        if (equip != null) {
            if (!player.getItemBySlot(equip).isEmpty() || !fitsEquipment(player, equip, stack)) {
                return 0;
            }
            ItemStack placed = equip.limit(stack.copy());
            player.setItemSlot(equip, placed);
            return placed.getCount();
        }
        if (SlotAddress.GROUP_INVENTORY.equals(origin.group()) && origin.index() >= 0 && origin.index() < Inventory.INVENTORY_SIZE) {
            if (!inv.getItem(origin.index()).isEmpty()) {
                return 0;
            }
            ItemStack placed = stack.copyWithCount(Math.min(stack.getCount(), inv.getMaxStackSize(stack)));
            inv.setItem(origin.index(), placed);
            return placed.getCount();
        }
        return 0;
    }

    private static boolean fitsEquipment(ServerPlayer player, EquipmentSlot slot, ItemStack stack) {
        if (slot == EquipmentSlot.OFFHAND) {
            return true;
        }
        return player.getEquipmentSlotForItem(stack) == slot;
    }
}
