package dev.garon.laidtorest.fabric;

import dev.garon.laidtorest.LaidToRest;
import dev.garon.laidtorest.command.LaidToRestCommands;
import dev.garon.laidtorest.corpse.CorpseEntity;
import dev.garon.laidtorest.death.DeathCapture;
import dev.garon.laidtorest.inventory.RecoveryService;
import dev.garon.laidtorest.menu.CorpseMenu;
import dev.garon.laidtorest.menu.HistoryMenu;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuType;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;

public final class LaidToRestFabric implements ModInitializer {
    private static final ResourceKey<EntityType<?>> CORPSE_KEY = ResourceKey.create(Registries.ENTITY_TYPE, LaidToRest.id("corpse"));

    public static final EntityType<CorpseEntity> CORPSE = Registry.register(BuiltInRegistries.ENTITY_TYPE, CORPSE_KEY,
        EntityType.Builder.<CorpseEntity>of(CorpseEntity::new, MobCategory.MISC)
            .sized(CorpseEntity.WIDTH, CorpseEntity.HEIGHT)
            .fireImmune()
            .noSummon()
            .clientTrackingRange(8)
            .updateInterval(2)
            .build(CORPSE_KEY));

    public static final MenuType<CorpseMenu> MENU = Registry.register(BuiltInRegistries.MENU, LaidToRest.id("corpse"),
        new MenuType<>(CorpseMenu::new, FeatureFlags.VANILLA_SET));

    public static final MenuType<HistoryMenu> HISTORY_MENU = Registry.register(BuiltInRegistries.MENU, LaidToRest.id("history"),
        new ExtendedMenuType<>(HistoryMenu::new, HistoryMenu.Data.STREAM_CODEC));

    @Override
    public void onInitialize() {
        LaidToRest.init(FabricLoader.getInstance().getConfigDir(), () -> CORPSE, () -> MENU, () -> HISTORY_MENU,
            (player, title, opening) -> player.openMenu(new ExtendedMenuProvider<HistoryMenu.Data>() {
                @Override
                public HistoryMenu.Data getScreenOpeningData(ServerPlayer p) {
                    return opening.data();
                }

                @Override
                public Component getDisplayName() {
                    return title;
                }

                @Override
                public AbstractContainerMenu createMenu(int id, Inventory inventory, Player p) {
                    return opening.menu().createMenu(id, inventory, p);
                }
            }));
        DeathCapture.enableSpawnBuffering();
        if (FabricLoader.getInstance().isModLoaded("trinkets_updated")) {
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
