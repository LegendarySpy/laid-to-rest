package dev.garon.laidtorest.neoforge;

import dev.garon.laidtorest.LaidToRest;
import dev.garon.laidtorest.client.CorpseRenderer;
import dev.garon.laidtorest.client.CorpseScreen;
import dev.garon.laidtorest.client.HistoryScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

@EventBusSubscriber(modid = LaidToRest.MOD_ID, value = Dist.CLIENT)
public final class LaidToRestNeoForgeClient {
    private LaidToRestNeoForgeClient() {
    }

    @SubscribeEvent
    static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(LaidToRestNeoForge.CORPSE.get(), CorpseRenderer::new);
    }

    @SubscribeEvent
    static void registerScreens(RegisterMenuScreensEvent event) {
        event.register(LaidToRestNeoForge.MENU.get(), CorpseScreen::new);
        event.register(LaidToRestNeoForge.HISTORY_MENU.get(), HistoryScreen::new);
    }
}
