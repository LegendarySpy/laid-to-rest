package dev.garon.laidtorest.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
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
    protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        extractDefaultSprite(graphics);
        graphics.item(icon, getX() + (getWidth() - 16) / 2, getY() + (getHeight() - 16) / 2);
    }
}
