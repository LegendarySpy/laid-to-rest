package dev.garon.laidtorest;

import com.mojang.logging.LogUtils;
import dev.garon.laidtorest.config.LaidToRestConfig;
import dev.garon.laidtorest.corpse.CorpseEntity;
import dev.garon.laidtorest.death.DeathCapture;
import dev.garon.laidtorest.interop.OtherBodies;
import dev.garon.laidtorest.menu.CorpseMenu;
import dev.garon.laidtorest.menu.HistoryMenu;
import dev.garon.laidtorest.storage.CorpseRecord;
import dev.garon.laidtorest.storage.CorpseStore;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.inventory.MenuType;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

public final class LaidToRest {
    public static final String MOD_ID = "laidtorest";
    public static final Logger LOG = LogUtils.getLogger();

    private static @Nullable Path configDir;
    private static @Nullable Supplier<EntityType<CorpseEntity>> corpseType;
    private static @Nullable Supplier<MenuType<CorpseMenu>> menuType;
    private static @Nullable Supplier<MenuType<HistoryMenu>> historyMenuType;
    private static @Nullable HistoryOpener historyOpener;
    private static LaidToRestConfig config = LaidToRestConfig.defaults();

    private LaidToRest() {
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    /** Opens the history menu the way the loader sends its opening data to the client. */
    public interface HistoryOpener {
        void open(ServerPlayer player, Component title, HistoryMenu.Opening opening);
    }

    /** Called once by each loader before any gameplay hook runs. */
    public static void init(Path loaderConfigDir, Supplier<EntityType<CorpseEntity>> corpse, Supplier<MenuType<CorpseMenu>> menu,
                            Supplier<MenuType<HistoryMenu>> historyMenu, HistoryOpener opener) {
        configDir = loaderConfigDir;
        corpseType = corpse;
        menuType = menu;
        historyMenuType = historyMenu;
        historyOpener = opener;
        config = LaidToRestConfig.load(loaderConfigDir.resolve(MOD_ID + "-server.properties"));
    }

    public static Path configDir() {
        if (configDir == null) {
            throw new IllegalStateException("Laid to Rest not initialized");
        }
        return configDir;
    }

    public static EntityType<CorpseEntity> corpseType() {
        if (corpseType == null) {
            throw new IllegalStateException("Laid to Rest not initialized");
        }
        return corpseType.get();
    }

    public static MenuType<CorpseMenu> menuType() {
        if (menuType == null) {
            throw new IllegalStateException("Laid to Rest not initialized");
        }
        return menuType.get();
    }

    public static MenuType<HistoryMenu> historyMenuType() {
        if (historyMenuType == null) {
            throw new IllegalStateException("Laid to Rest not initialized");
        }
        return historyMenuType.get();
    }

    public static void openHistory(ServerPlayer player, Component title, HistoryMenu.Opening opening) {
        if (historyOpener == null) {
            throw new IllegalStateException("Laid to Rest not initialized");
        }
        historyOpener.open(player, title, opening);
    }

    public static LaidToRestConfig config() {
        return config;
    }

    public static void onServerStarting(MinecraftServer server) {
        CorpseStore.open(server);
        CorpseStore.get(server).addListener(record -> CorpseEntity.onRecordChanged(server, record));
    }

    public static void onServerTick(MinecraftServer server) {
        CorpseStore store = CorpseStore.getIfOpen(server);
        if (store == null) {
            return;
        }
        store.tick();
        OtherBodies.tick();
        if (server.getTickCount() % 100 == 0) {
            respawnMissingBodies(server, store);
        }
        if (server.getTickCount() % 40 == 0) {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                DeathCapture.trackSafePosition(player);
            }
        }
    }

    /** A crash can save the world without a body that was spawned just before it, so spawn it again once its chunk is ticking. */
    private static void respawnMissingBodies(MinecraftServer server, CorpseStore store) {
        for (CorpseRecord record : List.copyOf(store.all())) {
            UUID projection = store.projection(record.id);
            ServerLevel level = server.getLevel(record.dimension);
            if (level == null || !record.bodyAvailable || !record.hasOutstanding() || record.anchor == null || projection != null) {
                continue;
            }
            BlockPos pos = BlockPos.containing(record.anchor);
            if (level.isPositionEntityTicking(pos)) {
                CorpseEntity.spawn(level, record);
            }
        }
    }

    public static void onPlayerLeave(ServerPlayer player) {
        DeathCapture.forget(player.getUUID());
        CorpseEntity.forgetPlayer(player.getUUID());
    }

    public static void onServerStopped(MinecraftServer server) {
        OtherBodies.clear();
        CorpseStore.close(server);
    }
}
