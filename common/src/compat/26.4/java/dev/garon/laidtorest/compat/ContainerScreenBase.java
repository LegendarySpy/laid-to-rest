package dev.garon.laidtorest.compat;

import java.util.Optional;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.components.inventory.SlotGroup;
import net.minecraft.client.gui.components.inventory.SlotWidget;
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
    protected void extractSlots(GuiGraphicsExtractor g) {
        super.extractSlots(g);
        extractOverSlots(g);
    }

    /** Slot groups span their whole bounding box, so widgets placed among the slots get the click first. */
    @Override
    public Optional<GuiEventListener> getChildAt(double x, double y) {
        for (GuiEventListener child : children()) {
            if (!(child instanceof SlotGroup) && child.isMouseOver(x, y)) {
                return Optional.of(child);
            }
        }
        return super.getChildAt(x, y);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        super.extractBackground(g);
        extractPanel(g);
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor g) {
        extractText(g);
    }

    @Override
    public void extractContents(GuiGraphicsExtractor g) {
        super.extractContents(g);
        SlotWidget hovered = getHoveredSlot();
        extractTooltips(g, g.mouseX(), g.mouseY(), hovered != null && hovered.isHovered() ? hovered.slot() : null);
    }
}
