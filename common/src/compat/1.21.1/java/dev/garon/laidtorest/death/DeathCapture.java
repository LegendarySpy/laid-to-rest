package dev.garon.laidtorest.death;

import dev.garon.laidtorest.LaidToRest;
import dev.garon.laidtorest.corpse.BodyEnvironment;
import dev.garon.laidtorest.corpse.BodyPose;
import dev.garon.laidtorest.corpse.CorpseEntity;
import dev.garon.laidtorest.corpse.Placement;
import dev.garon.laidtorest.corpse.SceneCause;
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
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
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
    private static final List<ItemEntity> BUFFER = new ArrayList<>();
    private static boolean buffering;
    private static @Nullable ServerPlayer bufferingFor;

    private record Context(Map<ItemStack, SlotAddress> provenance, DamageSource source, Vec3 pos, float yaw, boolean inWater,
                           boolean inLava, boolean onGround, int arrows, int stingers, boolean poisoned, boolean withered) {
    }

    private DeathCapture() {
    }

    public static void begin(ServerPlayer player, DamageSource source) {
        if (player.isSpectator() || player.serverLevel().getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY)) {
            return;
        }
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
            player.hasEffect(MobEffects.POISON), player.hasEffect(MobEffects.WITHER)));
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
        if (ctx == null || drops.isEmpty()) {
            return List.of();
        }
        CorpseStore store = CorpseStore.getIfOpen(player.server);
        if (store == null) {
            return List.of();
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

        List<ItemEntity> claimed = new ArrayList<>();
        for (ItemEntity drop : drops) {
            ItemStack stack = drop.getItem();
            if (stack.isEmpty() || record.entries().size() >= CorpseRecord.MAX_ENTRIES) {
                continue;
            }
            SlotAddress origin = ctx.provenance.getOrDefault(stack, SlotAddress.UNKNOWN);
            record.addEntry(origin, stack.copy());
            claimed.add(drop);
        }
        if (claimed.isEmpty()) {
            return List.of();
        }
        if (placement != null) {
            record.anchor = placement.pos();
        } else {
            record.bodyAvailable = false;
        }
        if (!store.create(record)) {
            LaidToRest.LOG.error("Could not persist a corpse for {}; leaving normal drops", player.getName().getString());
            return List.of();
        }
        if (placement != null) {
            CorpseEntity.spawn(level, record);
        }
        for (ItemEntity drop : claimed) {
            SlotAddress origin = ctx.provenance.getOrDefault(drop.getItem(), SlotAddress.UNKNOWN);
            for (InventoryProvider provider : RecoveryService.providers()) {
                if (provider.id().equals(origin.provider())) {
                    try {
                        provider.claimed(player, origin, drop.getItem());
                    } catch (RuntimeException e) {
                        LaidToRest.LOG.error("Provider {} failed to release {}", provider.id(), origin, e);
                    }
                }
            }
        }
        return claimed;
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
        ACTIVE.remove(player.getUUID());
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
    }
}
