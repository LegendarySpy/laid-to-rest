package dev.garon.laidtorest.neoforge;

import com.google.common.collect.HashMultimap;
import com.google.common.collect.Multimap;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ItemStack;
import top.theillusivec4.curios.api.SlotAttribute;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.type.capability.ICurioItem;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;

/** The parts of the Curios API that differ between Minecraft versions. */
final class CuriosSlots {
    private CuriosSlots() {
    }

    /** Slot-count modifiers a curio grants in a slot, keyed by slot id, read the way Curios does on its tick. */
    static Multimap<String, AttributeModifier> granted(ItemStack stack, SlotContext context) {
        Multimap<String, AttributeModifier> slots = HashMultimap.create();
        ICurioItem.forEachModifier(stack, context, (attribute, modifier) -> {
            if (attribute.value() instanceof SlotAttribute slot) {
                slots.put(slot.id(), modifier);
            }
        });
        return slots;
    }

    /** Curios leaves a respawned player's slot counts fixed until it reloads slot data, so reload when they lag behind. */
    static void resize(ICuriosItemHandler handler, ICurioStacksHandler slot) {
        double size = slot.getBaseSize();
        for (AttributeModifier modifier : slot.getModifiersByOperation(AttributeModifier.Operation.ADD_VALUE)) {
            size += modifier.amount();
        }
        for (AttributeModifier modifier : slot.getModifiersByOperation(AttributeModifier.Operation.ADD_MULTIPLIED_BASE)) {
            size += slot.getBaseSize() * modifier.amount();
        }
        for (AttributeModifier modifier : slot.getModifiersByOperation(AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL)) {
            size *= modifier.amount();
        }
        if ((int) size > slot.getSlots()) {
            handler.loadDatapacks();
        }
    }
}
