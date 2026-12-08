package dev.garon.laidtorest.compat;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** A button that draws its own contents; the drawing hook's signature differs between Minecraft versions. */
public abstract class ButtonBase extends Button {
    protected ButtonBase(int x, int y, int width, int height, Component label, OnPress onPress) {
        super(x, y, width, height, label, onPress, DEFAULT_NARRATION);
    }

    protected abstract void extractButton(GuiGraphicsExtractor graphics);

    @Override
    protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        extractButton(graphics);
    }
}
