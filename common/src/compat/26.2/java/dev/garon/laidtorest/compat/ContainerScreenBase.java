package dev.garon.laidtorest.compat;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import org.jspecify.annotations.Nullable;

/** Overrides the container screen drawing hooks, whose signatures differ between Minecraft versions. */
public abstract class ContainerScreenBase<T extends AbstractContainerMenu> extends AbstractContainerScreen<T> {
    protected ContainerScreenBase(T menu, Inventory inventory, Component title, int imageWidth, int imageHeight) {
        super(menu, inventory, title, imageWidth, imageHeight);
    }

    protected abstract void extractPanel(GuiGraphicsExtractor g);

    protected abstract void extractText(GuiGraphicsExtractor g);

    protected abstract void extractTooltips(GuiGraphicsExtractor g, int mouseX, int mouseY, @Nullable Slot hovered);

    /** Draws over the slots and their items, in screen coordinates. */
    protected void extractOverSlots(GuiGraphicsExtractor g) {
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        super.extractBackground(g, mouseX, mouseY, a);
        extractPanel(g);
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        extractText(g);
    }

    @Override
    protected void extractSlots(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        super.extractSlots(g, mouseX, mouseY);
        g.pose().pushMatrix();
        g.pose().translate(-leftPos, -topPos);
        extractOverSlots(g);
        g.pose().popMatrix();
    }

    @Override
    protected void extractTooltip(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        super.extractTooltip(g, mouseX, mouseY);
        extractTooltips(g, mouseX, mouseY, hoveredSlot);
    }
}
