package dev.garon.laidtorest.compat;

import net.minecraft.world.Container;
import net.minecraft.world.inventory.Slot;

/** A slot of a container block or entity; the slot constructor differs between Minecraft versions. */
public class ContainerSlot extends Slot {
    public ContainerSlot(Container container, int slot, int x, int y) {
        super(container, slot, x, y, Section.CONTAINER);
    }
}
