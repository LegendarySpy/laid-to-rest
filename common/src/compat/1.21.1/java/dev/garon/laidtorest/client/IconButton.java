package dev.garon.laidtorest.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

/** A vanilla button showing a down arrow; the label is used for narration and the tooltip. */
final class IconButton extends Button {
    IconButton(int x, int y, int width, int height, Component label, Component hint, OnPress onPress) {
        super(x, y, width, height, label, onPress, DEFAULT_NARRATION);
        setTooltip(Tooltip.create(Component.empty().append(label).append("\n").append(hint)));
    }

    @Override
    public void renderString(GuiGraphics graphics, Font font, int color) {
        int x = getX() + (getWidth() - 8) / 2;
        // Centers the 8 pixel arrow together with its 1 pixel shadow.
        int y = getY() + (getHeight() - 9) / 2;
        // Same shadow vanilla draws under button text.
        arrow(graphics, x + 1, y + 1, (color & 0xFCFCFC) >> 2 | color & 0xFF000000);
        arrow(graphics, x, y, color);
    }

    private static void arrow(GuiGraphics graphics, int x, int y, int color) {
        graphics.fill(x + 3, y, x + 5, y + 4, color);
        for (int row = 0; row < 4; row++) {
            graphics.fill(x + row, y + 4 + row, x + 8 - row, y + 5 + row, color);
        }
    }
}
