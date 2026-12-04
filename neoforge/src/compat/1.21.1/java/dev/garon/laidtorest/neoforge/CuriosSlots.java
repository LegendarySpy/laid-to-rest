package dev.garon.laidtorest.neoforge;

import com.google.common.collect.HashMultimap;
import com.google.common.collect.Multimap;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ItemStack;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotAttribute;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;

/** The parts of the Curios API that differ between Minecraft versions. */
final class CuriosSlots {
    private CuriosSlots() {
    }

    /** Slot-count modifiers a curio grants in a slot, keyed by slot id, read the way Curios does on its tick. */
    static Multimap<String, AttributeModifier> granted(ItemStack stack, SlotContext context) {
        Multimap<String, AttributeModifier> slots = HashMultimap.create();
        CuriosApi.getAttributeModifiers(context, CuriosApi.getSlotId(context), stack).forEach((attribute, modifier) -> {
            if (attribute.value() instanceof SlotAttribute slot) {
                slots.put(slot.getIdentifier(), modifier);
            }
        });
        return slots;
    }

    /** Curios 9 resizes slots as soon as their modifiers change. */
    static void resize(ICuriosItemHandler handler, ICurioStacksHandler slot) {
    }
}
