package dev.garon.laidtorest.neoforge;

import dev.garon.laidtorest.LaidToRest;
import dev.garon.laidtorest.command.LaidToRestCommands;
import dev.garon.laidtorest.corpse.CorpseEntity;
import dev.garon.laidtorest.death.DeathCapture;
import dev.garon.laidtorest.interop.OtherBodies;
import dev.garon.laidtorest.inventory.RecoveryService;
import dev.garon.laidtorest.menu.CorpseMenu;
import dev.garon.laidtorest.menu.HistoryMenu;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod(LaidToRest.MOD_ID)
public final class LaidToRestNeoForge {
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, LaidToRest.MOD_ID);
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, LaidToRest.MOD_ID);

    public static final DeferredHolder<EntityType<?>, EntityType<CorpseEntity>> CORPSE = ENTITIES.register("corpse",
        () -> EntityType.Builder.<CorpseEntity>of(CorpseEntity::new, MobCategory.MISC)
            .sized(CorpseEntity.WIDTH, CorpseEntity.HEIGHT)
            .fireImmune()
            .noSummon()
            .clientTrackingRange(8)
            .updateInterval(2)
            .build("corpse"));

    public static final DeferredHolder<MenuType<?>, MenuType<CorpseMenu>> MENU = MENUS.register("corpse",
        () -> IMenuTypeExtension.create((id, inv, buf) -> new CorpseMenu(id, inv)));

    public static final DeferredHolder<MenuType<?>, MenuType<HistoryMenu>> HISTORY_MENU = MENUS.register("history",
        () -> IMenuTypeExtension.create((id, inv, buf) -> new HistoryMenu(id, inv, HistoryMenu.Data.STREAM_CODEC.decode(buf))));

    public LaidToRestNeoForge(IEventBus modBus) {
        ENTITIES.register(modBus);
        MENUS.register(modBus);
        LaidToRest.init(FMLPaths.CONFIGDIR.get(), CORPSE, MENU, HISTORY_MENU, (player, title, opening) -> player.openMenu(
            new SimpleMenuProvider(opening.menu(), title), buf -> HistoryMenu.Data.STREAM_CODEC.encode(buf, opening.data())));

        if (ModList.get().isLoaded("curios")) {
            RecoveryService.registerProvider(new CuriosProvider());
        }

        IEventBus bus = NeoForge.EVENT_BUS;
        bus.addListener((ServerStartingEvent e) -> LaidToRest.onServerStarting(e.getServer()));
        bus.addListener((ServerStoppedEvent e) -> LaidToRest.onServerStopped(e.getServer()));
        bus.addListener((ServerTickEvent.Post e) -> LaidToRest.onServerTick(e.getServer()));
        bus.addListener((RegisterCommandsEvent e) -> LaidToRestCommands.register(e.getDispatcher()));
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer player) {
                LaidToRest.onPlayerLeave(player);
            }
        });
        bus.addListener((EntityJoinLevelEvent e) -> {
            if (e.getLevel() instanceof ServerLevel level) {
                OtherBodies.onEntityLoad(level, e.getEntity());
            }
        });
        bus.addListener((ChunkEvent.Load e) -> {
            if (e.getLevel() instanceof ServerLevel level && e.getChunk() instanceof LevelChunk chunk) {
                chunk.getBlockEntities().values().forEach(blockEntity -> OtherBodies.onBlockEntityLoad(level, blockEntity));
            }
        });
        // Lowest priority: other mods (accessory APIs, keep-on-death rules) have already settled the final drops.
        bus.addListener(EventPriority.LOWEST, true, LivingDropsEvent.class, LaidToRestNeoForge::onDrops);
    }

    private static void onDrops(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !DeathCapture.isCapturing(player)) {
            return;
        }
        List<ItemEntity> claimed = DeathCapture.claim(player, new ArrayList<>(event.getDrops()));
        event.getDrops().removeAll(claimed);
    }
}
