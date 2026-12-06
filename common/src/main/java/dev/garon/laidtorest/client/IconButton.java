package dev.garon.laidtorest.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;

/** A vanilla button showing a down arrow; the label is used for narration and the tooltip. */
final class IconButton extends Button {
    IconButton(int x, int y, int width, int height, Component label, Component hint, OnPress onPress) {
        super(x, y, width, height, label, onPress, DEFAULT_NARRATION);
        setTooltip(Tooltip.create(Component.empty().append(label).append("\n").append(hint)));
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        extractDefaultSprite(graphics);
        int color = ARGB.color(alpha, active ? 0xFFFFFF : 0xA0A0A0);
        int x = getX() + (getWidth() - 8) / 2;
        // Centers the 8 pixel arrow together with its 1 pixel shadow.
        int y = getY() + (getHeight() - 9) / 2;
        arrow(graphics, x + 1, y + 1, ARGB.scaleRGB(color, 0.25f));
        arrow(graphics, x, y, color);
    }

    private static void arrow(GuiGraphicsExtractor graphics, int x, int y, int color) {
        graphics.fill(x + 3, y, x + 5, y + 4, color);
        for (int row = 0; row < 4; row++) {
            graphics.fill(x + row, y + 4 + row, x + 8 - row, y + 5 + row, color);
        }
    }
}
