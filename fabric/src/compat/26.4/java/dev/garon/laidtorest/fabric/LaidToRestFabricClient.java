package dev.garon.laidtorest.fabric;

import dev.garon.laidtorest.client.CorpseRenderer;
import dev.garon.laidtorest.client.CorpseScreen;
import dev.garon.laidtorest.client.HistoryScreen;
import dev.garon.laidtorest.corpse.CorpseEntity;
import dev.garon.laidtorest.menu.CorpseMenu;
import dev.garon.laidtorest.menu.HistoryMenu;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;

public final class LaidToRestFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRendererProvider<CorpseEntity> renderer = CorpseRenderer::new;
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER, BuiltInRegistries.ENTITY_TYPE.getKey(LaidToRestFabric.CORPSE), renderer);
        MenuScreens.ScreenConstructor<CorpseMenu, CorpseScreen> screen = CorpseScreen::new;
        Registry.register(BuiltInClientRegistries.MENU_SCREEN, BuiltInRegistries.MENU.getKey(LaidToRestFabric.MENU), screen);
        MenuScreens.ScreenConstructor<HistoryMenu, HistoryScreen> history = HistoryScreen::new;
        Registry.register(BuiltInClientRegistries.MENU_SCREEN, BuiltInRegistries.MENU.getKey(LaidToRestFabric.HISTORY_MENU), history);
    }
}
