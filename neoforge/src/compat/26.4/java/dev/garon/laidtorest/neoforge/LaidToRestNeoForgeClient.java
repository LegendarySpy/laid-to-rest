package dev.garon.laidtorest.neoforge;

import dev.garon.laidtorest.LaidToRest;
import dev.garon.laidtorest.client.CorpseRenderer;
import dev.garon.laidtorest.client.CorpseScreen;
import dev.garon.laidtorest.client.HistoryScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.registries.DependentDeferredRegister;

@Mod(value = LaidToRest.MOD_ID, dist = Dist.CLIENT)
public final class LaidToRestNeoForgeClient {
    public LaidToRestNeoForgeClient(IEventBus modBus) {
        var renderers = DependentDeferredRegister.createEntityRenderers(LaidToRest.MOD_ID);
        renderers.registerRenderer(LaidToRestNeoForge.CORPSE, CorpseRenderer::new);
        renderers.register(modBus);

        var screens = DependentDeferredRegister.createMenuScreens(LaidToRest.MOD_ID);
        screens.registerScreen(LaidToRestNeoForge.MENU, CorpseScreen::new);
        screens.registerScreen(LaidToRestNeoForge.HISTORY_MENU, HistoryScreen::new);
        screens.register(modBus);
    }
}
