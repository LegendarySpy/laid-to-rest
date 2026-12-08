package dev.garon.laidtorest.death;

import com.mojang.authlib.GameProfile;
import dev.garon.laidtorest.LaidToRest;
import dev.garon.laidtorest.corpse.BodyEnvironment;
import dev.garon.laidtorest.corpse.BodyPose;
import dev.garon.laidtorest.corpse.CorpseEntity;
import dev.garon.laidtorest.corpse.Placement;
import dev.garon.laidtorest.corpse.SceneCause;
import dev.garon.laidtorest.interop.OtherBodies;
import dev.garon.laidtorest.inventory.InventoryProvider;
import dev.garon.laidtorest.inventory.RecoveryService;
import dev.garon.laidtorest.inventory.SlotAddress;
import dev.garon.laidtorest.storage.CorpseRecord;
import dev.garon.laidtorest.storage.CorpseStore;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Turns one confirmed player death into one corpse record: begin, claim the final drops, end. */
public final class DeathCapture {
    private static final Map<UUID, Context> ACTIVE = new HashMap<>();
    private static final Map<UUID, GlobalPos> LAST_SAFE = new HashMap<>();
    private static final Map<UUID, CorpseRecord> KEPT = new HashMap<>();
    private static final List<ItemEntity> BUFFER = new ArrayList<>();
    private static boolean buffering;
    private static @Nullable ServerPlayer bufferingFor;

    private record Context(Map<ItemStack, SlotAddress> provenance, DamageSource source, Vec3 pos, float yaw, boolean inWater,
                           boolean inLava, boolean onGround, int arrows, int stingers, boolean poisoned, boolean withered, long epochMillis) {
    }

    private DeathCapture() {
    }

    public static void begin(ServerPlayer player, DamageSource source) {
        if (player.isSpectator() || player.serverLevel().getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY)) {
            return;
        }
        KEPT.remove(player.getUUID());
        Map<ItemStack, SlotAddress> provenance = new IdentityHashMap<>();
        for (InventoryProvider provider : RecoveryService.providers()) {
            try {
                provider.snapshot(player, provenance);
            } catch (RuntimeException e) {
                LaidToRest.LOG.error("Provider {} failed to snapshot {}", provider.id(), player.getName().getString(), e);
            }
        }
        ACTIVE.put(player.getUUID(), new Context(provenance, source, player.position(), player.getYRot(), player.isInWater(),
            player.isInLava(), player.onGround(), player.getArrowCount(), player.getStingerCount(),
            player.hasEffect(MobEffects.POISON), player.hasEffect(MobEffects.WITHER), System.currentTimeMillis()));
        if (buffering) {
            bufferingFor = player;
            BUFFER.clear();
        }
    }

    /** For loaders without a drop event: death drops are held here and claimed together when the drop phase ends. */
    public static void enableSpawnBuffering() {
        buffering = true;
    }

    /** Returns true if the item was taken into the pending capture and must not be added to the world. */
    public static boolean offerSpawn(ServerLevel level, ItemEntity item) {
        if (bufferingFor == null || bufferingFor.serverLevel() != level) {
            return false;
        }
        BUFFER.add(item);
        return true;
    }

    public static boolean isCapturing(ServerPlayer player) {
        return ACTIVE.containsKey(player.getUUID());
    }

    /** Takes custody of the drops; returns those now owned by a corpse, or none if the record could not be saved. */
    public static List<ItemEntity> claim(ServerPlayer player, List<ItemEntity> drops) {
        Context ctx = ACTIVE.get(player.getUUID());
        if (ctx == null) {
            return List.of();
        }
        List<ItemEntity> claimed = new ArrayList<>();
        List<OtherBodies.Item> items = new ArrayList<>();
        for (ItemEntity drop : drops) {
            ItemStack stack = drop.getItem();
            if (stack.isEmpty() || items.size() >= CorpseRecord.MAX_ENTRIES) {
                continue;
            }
            items.add(new OtherBodies.Item(ctx.provenance.getOrDefault(stack, SlotAddress.UNKNOWN), stack.copy()));
            claimed.add(drop);
        }
        if (!keep(player, ctx, items)) {
            return List.of();
        }
        for (ItemEntity drop : claimed) {
            release(player, ctx.provenance.getOrDefault(drop.getItem(), SlotAddress.UNKNOWN), drop.getItem());
        }
        return claimed;
    }

    /** Keeps what another corpse mod took from this death; its saved copies are matched back to the snapshot for their slots. */
    private static boolean keepTaken(ServerPlayer player, Context ctx, List<OtherBodies.Item> items) {
        Map<ItemStack, SlotAddress> unmatched = new IdentityHashMap<>(ctx.provenance);
        Map<ItemStack, SlotAddress> originals = new IdentityHashMap<>();
        List<OtherBodies.Item> resolved = new ArrayList<>();
        for (OtherBodies.Item item : items) {
            ItemStack original = unmatched.keySet().stream().filter(s -> ItemStack.matches(s, item.stack())).findFirst().orElse(null);
            if (original == null) {
                resolved.add(item);
                continue;
            }
            SlotAddress origin = unmatched.remove(original);
            originals.put(original, origin);
            resolved.add(new OtherBodies.Item(origin, item.stack()));
        }
        if (!keep(player, ctx, resolved)) {
            return false;
        }
        originals.forEach((original, origin) -> release(player, origin, original));
        return true;
    }

    private static void release(ServerPlayer player, SlotAddress origin, ItemStack stack) {
        for (InventoryProvider provider : RecoveryService.providers()) {
            if (provider.id().equals(origin.provider())) {
                try {
                    provider.claimed(player, origin, stack);
                } catch (RuntimeException e) {
                    LaidToRest.LOG.error("Provider {} failed to release {}", provider.id(), origin, e);
                }
            }
        }
    }

    /** Puts items into this death's body, creating it the first time; false if they could not be saved. */
    private static boolean keep(ServerPlayer player, Context ctx, List<OtherBodies.Item> items) {
        CorpseStore store = CorpseStore.getIfOpen(player.server);
        if (store == null || items.isEmpty() || items.size() > CorpseRecord.MAX_ENTRIES) {
            return false;
        }
        CorpseRecord kept = KEPT.get(player.getUUID());
        if (kept != null) {
            if (kept.entries().size() + items.size() > CorpseRecord.MAX_ENTRIES) {
                return false;
            }
            int before = kept.entries().size();
            items.forEach(item -> kept.addEntry(item.origin(), item.stack()));
            if (!store.commit(kept)) {
                kept.truncateEntries(before);
                return false;
            }
            store.history().update(kept);
            return true;
        }
        ServerLevel level = player.serverLevel();
        long seed = player.getRandom().nextLong();
        SceneCause cause = SceneCause.of(ctx.source);
        if (cause == SceneCause.GENERIC && level.getBlockState(BlockPos.containing(ctx.pos)).is(Blocks.COBWEB)) {
            cause = SceneCause.COBWEB;
        }
        if (cause == SceneCause.GENERIC && ctx.withered) {
            cause = SceneCause.WITHERED;
        } else if (cause == SceneCause.GENERIC && ctx.poisoned) {
            cause = SceneCause.POISON;
        }
        Vec3 sourcePos = ctx.source.getSourcePosition();
        float damageYaw = sourcePos != null && sourcePos.distanceToSqr(ctx.pos) > 1.0e-4
            ? (float) (Mth.atan2(sourcePos.z - ctx.pos.z, sourcePos.x - ctx.pos.x) * Mth.RAD_TO_DEG) - 90f
            : ctx.yaw + 180f;

        Placement.Result placement = Placement.find(level, ctx.pos, lastSafe(player, level));
        boolean tight = placement != null && placement.tight();
        BodyPose pose = BodyPose.forDeath(cause, ctx.inWater || ctx.inLava, tight, seed);

        CorpseRecord record = new CorpseRecord(
            UUID.randomUUID(), player.getUUID(), player.getGameProfile().getName(), new ResolvableProfile(player.getGameProfile()),
            level.dimension(), ctx.pos, level.getGameTime(), System.currentTimeMillis(),
            player.getCombatTracker().getDeathMessage(),
            ctx.source.typeHolder().unwrapKey().map(k -> k.location().toString()).orElse(""),
            cause, Mth.wrapDegrees(damageYaw), seed, cause == SceneCause.PROJECTILE ? Math.min(ctx.arrows, 12) : cause == SceneCause.STING ? Math.min(Math.max(ctx.stingers, 1), 12) : 0, pose
        );
        record.environment = ctx.inLava ? BodyEnvironment.LAVA : ctx.inWater ? BodyEnvironment.WATER
            : ctx.onGround ? BodyEnvironment.GROUND : BodyEnvironment.FALLING;

        if (!place(store, level, record, placement, items)) {
            LaidToRest.LOG.error("Could not persist a corpse for {}; leaving normal drops", player.getName().getString());
            return false;
        }
        KEPT.put(player.getUUID(), record);
        store.history().update(record);
        MutableComponent link = Component.translatable("laidtorest.history.link").withStyle(s -> s.withColor(ChatFormatting.GREEN)
            .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/" + LaidToRest.MOD_ID + " history"))
            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.translatable("laidtorest.history.link.hover"))));
        BlockPos at = BlockPos.containing(record.anchor);
        player.sendSystemMessage(record.bodyAvailable
            ? Component.translatable("laidtorest.history.body_chat", at.getX(), at.getY(), at.getZ()).append(" ").append(link)
            : link);
        return true;
    }

    /** Gives a body left by another corpse mod, outside of any death, a place among ours; {@code foreignStays} if its own copy is still in the world. */
    public static boolean adopt(ServerLevel level, OtherBodies.Body body, boolean foreignStays) {
        CorpseStore store = CorpseStore.getIfOpen(level.getServer());
        if (store == null) {
            return false;
        }
        CorpseRecord existing = store.get(body.id());
        if (existing != null) {
            UUID projection = store.projection(existing.id);
            if (existing.bodyAvailable && (projection == null || !(level.getEntity(projection) instanceof CorpseEntity))) {
                CorpseEntity.spawn(level, existing);
                store.markDirty(existing);
            }
            return store.markAdopted(body.id());
        }
        if (store.isAdopted(body.id())) {
            return true;
        }
        if (body.items().size() > CorpseRecord.MAX_ENTRIES) {
            return false;
        }
        long seed = level.getRandom().nextLong();
        Placement.Result placement = Placement.find(level, new Vec3(body.pos().x, Math.max(body.pos().y, level.getMinBuildHeight() + 1), body.pos().z), null);
        ServerPlayer online = level.getServer().getPlayerList().getPlayer(body.owner());
        CorpseRecord record = new CorpseRecord(
            body.id(), body.owner(), body.ownerName(), new ResolvableProfile(online != null ? online.getGameProfile() : new GameProfile(body.owner(), body.ownerName())),
            level.dimension(), body.pos(), level.getGameTime(), System.currentTimeMillis(), body.message(), "",
            SceneCause.GENERIC, level.getRandom().nextFloat() * 360f - 180f, seed, 0,
            BodyPose.forDeath(SceneCause.GENERIC, false, placement != null && placement.tight(), seed)
        );
        if (!place(store, level, record, placement, body.items())) {
            return false;
        }
        if (store.markAdopted(body.id()) || !foreignStays) {
            return true;
        }
        // Without the marker the foreign body stays, so ours must not hold the same items.
        UUID projection = store.projection(record.id);
        if (projection != null && level.getEntity(projection) instanceof CorpseEntity projected) {
            projected.discard();
        }
        record.deleteContents();
        record.lifecycle = CorpseRecord.Lifecycle.RECOVERED;
        store.commit(record);
        store.complete(record);
        return false;
    }

    private static boolean place(CorpseStore store, ServerLevel level, CorpseRecord record, Placement.@Nullable Result placement,
                                 List<OtherBodies.Item> items) {
        items.forEach(item -> record.addEntry(item.origin(), item.stack()));
        if (placement != null) {
            record.anchor = placement.pos();
        } else {
            record.bodyAvailable = false;
        }
        if (!store.create(record)) {
            return false;
        }
        if (placement != null) {
            CorpseEntity.spawn(level, record);
        }
        return true;
    }

    public static void end(ServerPlayer player) {
        if (bufferingFor == player) {
            bufferingFor = null;
            List<ItemEntity> drops = List.copyOf(BUFFER);
            BUFFER.clear();
            List<ItemEntity> claimed = claim(player, drops);
            for (ItemEntity drop : drops) {
                if (!claimed.contains(drop)) {
                    player.serverLevel().addFreshEntity(drop);
                }
            }
        }
        Context ctx = ACTIVE.get(player.getUUID());
        if (ctx != null && LaidToRest.config().replaceOtherCorpseMods()) {
            // Other mods stamp the death a moment before the drop phase starts.
            OtherBodies.takeFromDeath(player, ctx.pos, ctx.epochMillis - 1000, items -> keepTaken(player, ctx, items));
        }
        ACTIVE.remove(player.getUUID());
        KEPT.remove(player.getUUID());
    }

    /** Low-frequency hint for void and unsafe deaths; never written to disk. */
    public static void trackSafePosition(ServerPlayer player) {
        if (player.isAlive() && player.onGround() && !player.isInLava() && !player.isSpectator()
            && player.getY() > player.level().getMinBuildHeight() + 2) {
            LAST_SAFE.put(player.getUUID(), GlobalPos.of(player.level().dimension(), player.blockPosition()));
        }
    }

    private static @Nullable BlockPos lastSafe(ServerPlayer player, ServerLevel level) {
        if (!LaidToRest.config().fallbackToLastSafePosition()) {
            return null;
        }
        GlobalPos pos = LAST_SAFE.get(player.getUUID());
        return pos != null && pos.dimension().equals(level.dimension()) ? pos.pos() : null;
    }

    public static void forget(UUID player) {
        LAST_SAFE.remove(player);
        ACTIVE.remove(player);
        KEPT.remove(player);
    }
}
