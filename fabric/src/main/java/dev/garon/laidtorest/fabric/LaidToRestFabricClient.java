package dev.garon.laidtorest.fabric;

import dev.garon.laidtorest.client.CorpseRenderer;
import dev.garon.laidtorest.client.CorpseScreen;
import dev.garon.laidtorest.client.HistoryScreen;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.entity.EntityRenderers;

public final class LaidToRestFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRenderers.register(LaidToRestFabric.CORPSE, CorpseRenderer::new);
        MenuScreens.register(LaidToRestFabric.MENU, CorpseScreen::new);
        MenuScreens.register(LaidToRestFabric.HISTORY_MENU, HistoryScreen::new);
    }
}
