package dev.garon.laidtorest.inventory;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.world.entity.EquipmentSlot;

/** Where a stack lived before death; provider-scoped so modded slot layouts never collide with vanilla. */
public record SlotAddress(String provider, String group, int index, boolean cosmetic) {
    public static final String VANILLA = "minecraft";
    public static final String GENERIC = "generic";
    public static final String GROUP_INVENTORY = "inventory";
    public static final String GROUP_EQUIPMENT = "equipment";

    public static final SlotAddress UNKNOWN = new SlotAddress(GENERIC, "", 0, false);

    public static final Codec<SlotAddress> CODEC = RecordCodecBuilder.create(i -> i.group(
        Codec.STRING.fieldOf("provider").forGetter(SlotAddress::provider),
        Codec.STRING.optionalFieldOf("group", "").forGetter(SlotAddress::group),
        Codec.INT.optionalFieldOf("index", 0).forGetter(SlotAddress::index),
        Codec.BOOL.optionalFieldOf("cosmetic", false).forGetter(SlotAddress::cosmetic)
    ).apply(i, SlotAddress::new));

    public static SlotAddress inventory(int index) {
        return new SlotAddress(VANILLA, GROUP_INVENTORY, index, false);
    }

    public static SlotAddress equipment(EquipmentSlot slot) {
        return new SlotAddress(VANILLA, GROUP_EQUIPMENT, slot.getFilterFlag(), false);
    }

    public boolean isVanilla() {
        return VANILLA.equals(provider);
    }

    public EquipmentSlot equipmentSlot() {
        if (!isVanilla() || !GROUP_EQUIPMENT.equals(group)) {
            return null;
        }
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (slot.getFilterFlag() == index) {
                return slot;
            }
        }
        return null;
    }
}
