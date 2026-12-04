package dev.garon.laidtorest.neoforge;

import dev.garon.laidtorest.inventory.InventoryProvider;
import dev.garon.laidtorest.inventory.SlotAddress;
import java.util.Map;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

/** Curios slots. Only loaded when Curios is present. */
final class CuriosProvider implements InventoryProvider {
    static final String ID = "curios";

    @Override
    public String id() {
        return ID;
    }

    @Override
    public void snapshot(ServerPlayer player, Map<ItemStack, SlotAddress> provenance) {
        ICuriosItemHandler handler = CuriosApi.getCuriosInventory(player).orElse(null);
        if (handler == null) {
            return;
        }
        for (Map.Entry<String, ICurioStacksHandler> entry : handler.getCurios().entrySet()) {
            record(provenance, entry.getKey(), entry.getValue().getStacks(), false);
            record(provenance, entry.getKey(), entry.getValue().getCosmeticStacks(), true);
        }
    }

    private static void record(Map<ItemStack, SlotAddress> provenance, String slot, IDynamicStackHandler stacks, boolean cosmetic) {
        for (int i = 0; i < stacks.getSlots(); i++) {
            ItemStack stack = stacks.getStackInSlot(i);
            if (!stack.isEmpty()) {
                provenance.put(stack, new SlotAddress(ID, slot, i, cosmetic));
            }
        }
    }

    @Override
    public int restoreToOrigin(ServerPlayer player, SlotAddress origin, ItemStack stack) {
        ICuriosItemHandler handler = CuriosApi.getCuriosInventory(player).orElse(null);
        if (handler == null) {
            return 0;
        }
        ICurioStacksHandler slot = handler.getCurios().get(origin.group());
        int index = origin.index();
        if (slot != null && index >= slot.getSlots()) {
            CuriosSlots.resize(handler, slot);
            slot = handler.getCurios().get(origin.group());
        }
        if (slot == null) {
            return 0;
        }
        IDynamicStackHandler stacks = origin.cosmetic() ? slot.getCosmeticStacks() : slot.getStacks();
        if (index < 0 || index >= stacks.getSlots() || !stacks.getStackInSlot(index).isEmpty()) {
            return 0;
        }
        SlotContext context = new SlotContext(origin.group(), player, index, origin.cosmetic(), true);
        if (!CuriosApi.isStackValid(context, stack) || !CuriosApi.getCurio(stack).map(c -> c.canEquip(context)).orElse(true)) {
            return 0;
        }
        ItemStack placed = stack.copyWithCount(Math.min(stack.getCount(), stack.getMaxStackSize()));
        stacks.setStackInSlot(index, placed);
        // Curios itself only adds the slots this curio grants on its next tick.
        if (!origin.cosmetic() && handler.isSlotActive(origin.group(), index)) {
            handler.addTransientSlotModifiers(CuriosSlots.granted(placed, context));
        }
        return placed.getCount();
    }
}
