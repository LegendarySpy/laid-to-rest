package dev.garon.laidtorest.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** A vanilla button showing an item icon; the label is used for narration and the tooltip. */
final class IconButton extends Button {
    private final ItemStack icon;

    IconButton(int x, int y, int width, int height, ItemStack icon, Component label, Component hint, OnPress onPress) {
        super(x, y, width, height, label, onPress, DEFAULT_NARRATION);
        this.icon = icon;
        setTooltip(Tooltip.create(Component.empty().append(label).append("\n").append(hint)));
    }

    @Override
    public void renderString(GuiGraphics graphics, Font font, int color) {
        graphics.renderItem(icon, getX() + (getWidth() - 16) / 2, getY() + (getHeight() - 16) / 2);
    }
}
