package dev.garon.laidtorest.fabric;

import dev.garon.laidtorest.LaidToRest;
import dev.garon.laidtorest.command.LaidToRestCommands;
import dev.garon.laidtorest.corpse.CorpseEntity;
import dev.garon.laidtorest.death.DeathCapture;
import dev.garon.laidtorest.inventory.RecoveryService;
import dev.garon.laidtorest.menu.CorpseMenu;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;

public final class LaidToRestFabric implements ModInitializer {
    public static final EntityType<CorpseEntity> CORPSE = Registry.register(BuiltInRegistries.ENTITY_TYPE, LaidToRest.id("corpse"),
        EntityType.Builder.<CorpseEntity>of(CorpseEntity::new, MobCategory.MISC)
            .sized(CorpseEntity.WIDTH, CorpseEntity.HEIGHT)
            .fireImmune()
            .noSummon()
            .clientTrackingRange(8)
            .updateInterval(2)
            .build("corpse"));

    public static final MenuType<CorpseMenu> MENU = Registry.register(BuiltInRegistries.MENU, LaidToRest.id("corpse"),
        new MenuType<>(CorpseMenu::new, FeatureFlags.VANILLA_SET));

    @Override
    public void onInitialize() {
        LaidToRest.init(FabricLoader.getInstance().getConfigDir(), () -> CORPSE, () -> MENU);
        DeathCapture.enableSpawnBuffering();
        if (FabricLoader.getInstance().isModLoaded("trinkets")) {
            RecoveryService.registerProvider(new TrinketsProvider());
        }
        ServerLifecycleEvents.SERVER_STARTING.register(LaidToRest::onServerStarting);
        ServerLifecycleEvents.SERVER_STOPPED.register(LaidToRest::onServerStopped);
        ServerTickEvents.END_SERVER_TICK.register(LaidToRest::onServerTick);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> LaidToRest.onPlayerLeave(handler.player));
        CommandRegistrationCallback.EVENT.register((dispatcher, context, selection) -> LaidToRestCommands.register(dispatcher));
        if (FabricLoader.getInstance().isModLoaded("universal-graves")) {
            UniversalGraves.register();
        }
    }
}
