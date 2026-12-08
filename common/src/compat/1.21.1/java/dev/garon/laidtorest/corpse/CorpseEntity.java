package dev.garon.laidtorest.corpse;

import com.mojang.authlib.properties.PropertyMap;
import dev.garon.laidtorest.LaidToRest;
import dev.garon.laidtorest.inventory.CustodyEntry;
import dev.garon.laidtorest.inventory.RecoveryResult;
import dev.garon.laidtorest.inventory.RecoveryService;
import dev.garon.laidtorest.menu.CorpseMenu;
import dev.garon.laidtorest.storage.CorpseRecord;
import dev.garon.laidtorest.storage.CorpseStore;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** The visible body: a projection of a {@link CorpseRecord}. Removing it never touches the items. */
public class CorpseEntity extends Entity {
    public static final float WIDTH = 1.0f;
    public static final float HEIGHT = 0.5f;

    /** Equipment slots shown on the body, in display order. */
    public static final EquipmentSlot[] SHOWN = {
        EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND
    };

    public static final int FLAG_SKELETON = 1;
    public static final int FLAG_MARKER = 2;
    /** Share of the empty-body time after which an emptied body is bones, and after which the bones sink. */
    public static final float DECAY_BONES = 0.35f;
    public static final float DECAY_SINK = 0.7f;

    private static final EntityDataAccessor<String> DATA_CORPSE_ID = SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<CompoundTag> DATA_PROFILE = SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<String> DATA_OWNER_NAME = SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Component> DATA_DEATH_MESSAGE = SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.COMPONENT);
    private static final EntityDataAccessor<Byte> DATA_POSE = SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> DATA_CAUSE = SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> DATA_ENV = SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> DATA_FLAGS = SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Float> DATA_DECAY = SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Byte> DATA_PROJECTILES = SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Float> DATA_BODY_YAW = SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_DAMAGE_YAW = SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Long> DATA_SEED = SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Long> DATA_DEATH_TIME = SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Long> DATA_ENV_SINCE = SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Long> DATA_DEATH_EPOCH = SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Optional<BlockPos>> DATA_BURIAL = SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.OPTIONAL_BLOCK_POS);
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static final EntityDataAccessor<ItemStack>[] DATA_EQUIPMENT = new EntityDataAccessor[SHOWN.length];

    static {
        for (int i = 0; i < SHOWN.length; i++) {
            DATA_EQUIPMENT[i] = SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.ITEM_STACK);
        }
    }

    // Water/lava movement stays within this horizontal distance of where the body entered the fluid.
    private static final double MAX_DRIFT = 3.0;
    private static final double MAX_RISE = 0.04;
    private static final double DRIFT_SPEED = 0.015;
    private static final double MAX_FALL = 0.6;
    private static final int MARKER_SEARCH = 4;
    private static final Map<UUID, Long> LAST_QUICK = new HashMap<>();

    private @Nullable UUID corpseId;
    private @Nullable Vec3 floatAnchor;
    private static final int PUNCHES_TO_CLEAR = 3;

    private double lerpX;
    private double lerpY;
    private double lerpZ;
    private int lerpSteps;
    private @Nullable ResolvableProfile cachedProfile;
    private @Nullable CompoundTag cachedProfileTag;
    private boolean bound;
    private int emptyTicks;
    private int punches;
    private long lastPunch;

    /** Client-only render cache: which nearby block tops can hold a ground decal. */
    public int decalMask;
    public long decalCell = Long.MIN_VALUE;
    public int decalCheckedTick;

    public CorpseEntity(EntityType<? extends CorpseEntity> type, Level level) {
        super(type, level);
    }

    /** Server sends positions every couple of ticks; the client glides between them. */
    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        lerpX = x;
        lerpY = y;
        lerpZ = z;
        lerpSteps = 3;
    }

    private void lerpStep() {
        if (lerpSteps > 0) {
            setPos(getX() + (lerpX - getX()) / lerpSteps, getY() + (lerpY - getY()) / lerpSteps, getZ() + (lerpZ - getZ()) / lerpSteps);
            lerpSteps--;
        }
    }

    /** Bodies taken over from another corpse mod while their owner was offline were saved without the skin. */
    private void fetchSkin(ServerLevel level, CorpseRecord record) {
        new ResolvableProfile(Optional.empty(), Optional.of(record.owner), new PropertyMap()).resolve().thenAcceptAsync(profile -> {
            if (!profile.properties().isEmpty() && record.profile.properties().isEmpty()) {
                record.profile = profile;
                CorpseStore.get(level.getServer()).markDirty(record);
                if (!isRemoved()) {
                    syncFromRecord(record);
                }
            }
        }, level.getServer());
    }

    @Override
    protected Component getTypeName() {
        String owner = ownerName();
        return owner.isEmpty() ? super.getTypeName() : Component.translatable("laidtorest.menu.title", owner);
    }

    public static AABB boxAt(Vec3 pos) {
        return new AABB(pos.x - WIDTH / 2, pos.y, pos.z - WIDTH / 2, pos.x + WIDTH / 2, pos.y + HEIGHT, pos.z + WIDTH / 2);
    }

    public static CorpseEntity spawn(ServerLevel level, CorpseRecord record) {
        CorpseEntity e = new CorpseEntity(LaidToRest.corpseType(), level);
        e.corpseId = record.id;
        e.moveTo(record.anchor.x, record.anchor.y, record.anchor.z, bodyYaw(record), 0f);
        e.syncFromRecord(record);
        if (record.environment == BodyEnvironment.WATER || record.environment == BodyEnvironment.LAVA) {
            e.floatAnchor = record.anchor;
        }
        level.addFreshEntity(e);
        record.bodyAvailable = true;
        return e;
    }

    private static float bodyYaw(CorpseRecord record) {
        // Bodies fall away from the blow: head points away from where the damage came from, with a little jitter.
        float jitter = ((record.seed >>> 8) & 31) - 15;
        return record.damageYaw + 180f + jitter;
    }

    // ---- synced data ----

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_CORPSE_ID, "");
        builder.define(DATA_PROFILE, new CompoundTag());
        builder.define(DATA_OWNER_NAME, "");
        builder.define(DATA_DEATH_MESSAGE, Component.empty());
        builder.define(DATA_POSE, (byte) 0);
        builder.define(DATA_CAUSE, (byte) 0);
        builder.define(DATA_ENV, (byte) 0);
        builder.define(DATA_FLAGS, (byte) 0);
        builder.define(DATA_DECAY, 0f);
        builder.define(DATA_PROJECTILES, (byte) 0);
        builder.define(DATA_BODY_YAW, 0f);
        builder.define(DATA_DAMAGE_YAW, 0f);
        builder.define(DATA_SEED, 0L);
        builder.define(DATA_DEATH_TIME, 0L);
        builder.define(DATA_ENV_SINCE, 0L);
        builder.define(DATA_DEATH_EPOCH, 0L);
        builder.define(DATA_BURIAL, Optional.empty());
        for (EntityDataAccessor<ItemStack> a : DATA_EQUIPMENT) {
            builder.define(a, ItemStack.EMPTY);
        }
    }

    /** Copies presentation from the record. Shown equipment is a render copy of what remains in custody. */
    public void syncFromRecord(CorpseRecord record) {
        entityData.set(DATA_CORPSE_ID, record.id.toString());
        entityData.set(DATA_PROFILE, (CompoundTag) ResolvableProfile.CODEC.encodeStart(NbtOps.INSTANCE, record.profile).result().orElseGet(CompoundTag::new));
        entityData.set(DATA_OWNER_NAME, record.ownerName);
        entityData.set(DATA_DEATH_MESSAGE, record.deathMessage);
        entityData.set(DATA_POSE, (byte) record.pose.ordinal());
        entityData.set(DATA_CAUSE, (byte) record.cause.ordinal());
        entityData.set(DATA_ENV, (byte) record.environment.ordinal());
        entityData.set(DATA_PROJECTILES, (byte) record.projectileCount);
        entityData.set(DATA_BODY_YAW, bodyYaw(record));
        entityData.set(DATA_DAMAGE_YAW, record.damageYaw);
        entityData.set(DATA_SEED, record.seed);
        entityData.set(DATA_DEATH_TIME, record.deathGameTime);
        entityData.set(DATA_ENV_SINCE, record.environmentSince);
        entityData.set(DATA_DEATH_EPOCH, record.deathEpochMillis);
        entityData.set(DATA_BURIAL, Optional.ofNullable(record.burialAnchor));
        for (int i = 0; i < SHOWN.length; i++) {
            entityData.set(DATA_EQUIPMENT[i], shownStack(record, SHOWN[i]));
        }
        setFlag(FLAG_SKELETON, isSkeletonAge(record) || decay() >= DECAY_BONES);
    }

    private static ItemStack shownStack(CorpseRecord record, EquipmentSlot slot) {
        for (CustodyEntry e : record.entries()) {
            if (!e.isLocked() && !e.stack().isEmpty() && e.origin().equipmentSlot() == slot) {
                return e.stack().copyWithCount(1);
            }
        }
        return ItemStack.EMPTY;
    }

    private static boolean isSkeletonAge(CorpseRecord record) {
        int minutes = LaidToRest.config().skeletonAfterMinutes();
        return minutes > 0 && record.loadedAgeTicks >= minutes * 1200L;
    }

    private void setFlag(int flag, boolean on) {
        byte f = entityData.get(DATA_FLAGS);
        entityData.set(DATA_FLAGS, (byte) (on ? f | flag : f & ~flag));
    }

    public boolean hasFlag(int flag) {
        return (entityData.get(DATA_FLAGS) & flag) != 0;
    }

    public @Nullable UUID corpseId() {
        if (corpseId == null) {
            String s = entityData.get(DATA_CORPSE_ID);
            if (!s.isEmpty()) {
                try {
                    corpseId = UUID.fromString(s);
                } catch (IllegalArgumentException ignored) {
                    return null;
                }
            }
        }
        return corpseId;
    }

    public ResolvableProfile profile() {
        CompoundTag tag = entityData.get(DATA_PROFILE);
        if (cachedProfile == null || !tag.equals(cachedProfileTag)) {
            cachedProfileTag = tag.copy();
            cachedProfile = ResolvableProfile.CODEC.parse(NbtOps.INSTANCE, tag).result()
                .orElseGet(() -> new ResolvableProfile(new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "")));
        }
        return cachedProfile;
    }

    public String ownerName() {
        return entityData.get(DATA_OWNER_NAME);
    }

    public Component deathMessage() {
        return entityData.get(DATA_DEATH_MESSAGE);
    }

    public BodyPose bodyPose() {
        return BodyPose.byId(entityData.get(DATA_POSE));
    }

    public SceneCause cause() {
        return SceneCause.byId(entityData.get(DATA_CAUSE));
    }

    public BodyEnvironment environment() {
        return BodyEnvironment.byId(entityData.get(DATA_ENV));
    }

    public int projectileCount() {
        return entityData.get(DATA_PROJECTILES);
    }

    /** Exact facing from the record; entity rotation packets are quantized and would make bodies twitch. */
    public float bodyYaw() {
        return entityData.get(DATA_BODY_YAW);
    }

    public float damageYaw() {
        return entityData.get(DATA_DAMAGE_YAW);
    }

    public long seed() {
        return entityData.get(DATA_SEED);
    }

    public long deathGameTime() {
        return entityData.get(DATA_DEATH_TIME);
    }

    public long environmentSince() {
        return entityData.get(DATA_ENV_SINCE);
    }

    public long deathEpochMillis() {
        return entityData.get(DATA_DEATH_EPOCH);
    }

    public Optional<BlockPos> burialAnchor() {
        return entityData.get(DATA_BURIAL);
    }

    public ItemStack shownEquipment(EquipmentSlot slot) {
        for (int i = 0; i < SHOWN.length; i++) {
            if (SHOWN[i] == slot) {
                return entityData.get(DATA_EQUIPMENT[i]);
            }
        }
        return ItemStack.EMPTY;
    }

    // ---- ticking ----

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) {
            lerpStep();
            if (level().isClientSide() && dev.garon.laidtorest.client.ClientSettings.deathScenes()) {
                tickSceneParticles();
            }
            return;
        }
        CorpseRecord record = record(level.getServer());
        if (record == null) {
            LaidToRest.LOG.warn("Removing corpse projection {} with no record", corpseId);
            discard();
            return;
        }
        if (!bound) {
            if (!CorpseStore.get(level.getServer()).bindProjection(record.id, getUUID(), id -> isLiveEntity(level.getServer(), id))) {
                LaidToRest.LOG.warn("Removing duplicate projection of corpse {}", record.id);
                discard();
                return;
            }
            bound = true;
            record.bodyAvailable = true;
            syncFromRecord(record);
            if (record.profile.properties().isEmpty()) {
                fetchSkin(level, record);
            }
        }
        record.loadedAgeTicks++;
        if (record.loadedAgeTicks % 200 == 0) {
            setFlag(FLAG_SKELETON, isSkeletonAge(record) || decay() >= DECAY_BONES);
            CorpseStore.get(level.getServer()).markDirty(record);
        }
        if (!record.hasOutstanding()) {
            float decay = decayAt(++emptyTicks);
            if (decay >= 1f && !RecoveryService.isMutating(record.id)) {
                crumble(level, record);
            } else if (emptyTicks % 20 == 0 || emptyTicks == 1) {
                entityData.set(DATA_DECAY, decay);
                if (decay >= DECAY_BONES && !hasFlag(FLAG_SKELETON)) {
                    setFlag(FLAG_SKELETON, true);
                    level.sendParticles(ParticleTypes.ASH, getX(), getY() + 0.2, getZ(), 20, 0.4, 0.1, 0.4, 0.01);
                }
            }
            return;
        }
        if (emptyTicks > 0) {
            emptyTicks = 0;
            entityData.set(DATA_DECAY, 0f);
            setFlag(FLAG_SKELETON, isSkeletonAge(record));
        }
        if (hasFlag(FLAG_MARKER) || record.burialAnchor != null) {
            if (tickCount % 10 == 0) {
                tickBurial(level, record);
            }
            return;
        }
        tickMovement(level, record);
        if (tickCount % 10 == 0) {
            checkBuried(level, record);
        }
    }

    /** A few short-lived particles derived from scene age; nothing persists per body. */
    private void tickSceneParticles() {
        if (hasFlag(FLAG_MARKER) || hasFlag(FLAG_SKELETON)) {
            return;
        }
        long age = level().getGameTime() - deathGameTime();
        long envAge = level().getGameTime() - environmentSince();
        var random = getRandom();
        double x = getX() + (random.nextDouble() - 0.5) * 0.8;
        double z = getZ() + (random.nextDouble() - 0.5) * 0.8;
        double y = getY() + 0.3;
        switch (cause()) {
            case LAVA, FIRE -> {
                if (age < 1200 && random.nextFloat() < 0.08f * (1f - age / 1200f)) {
                    level().addParticle(ParticleTypes.SMOKE, x, y, z, 0, 0.02, 0);
                }
                if (age < 900 && random.nextFloat() < 0.015f) {
                    level().addParticle(ParticleTypes.SMALL_FLAME, x, y - 0.1, z, 0, 0.005, 0);
                }
            }
            case POISON -> {
                if (age < 2400 && random.nextFloat() < 0.02f) {
                    level().addParticle(ParticleTypes.WITCH, x, y, z, 0, 0.01, 0);
                }
            }
            case SONIC -> {
                if (age < 2400 && random.nextFloat() < 0.015f) {
                    level().addParticle(ParticleTypes.SCULK_SOUL, x, y, z, 0, 0.02, 0);
                }
            }
            case WITHERED -> {
                if (age < 1200 && random.nextFloat() < 0.03f) {
                    level().addParticle(ParticleTypes.SMOKE, x, y, z, 0, 0.01, 0);
                }
            }
            case FREEZING -> {
                if (random.nextFloat() < 0.01f) {
                    level().addParticle(ParticleTypes.SNOWFLAKE, x, y + 0.2, z, 0, -0.01, 0);
                }
            }
            default -> {
            }
        }
        boolean drying = cause() == SceneCause.DROWNING && environment() == BodyEnvironment.GROUND && envAge < 6000;
        if (drying && random.nextFloat() < 0.04f * (1f - envAge / 6000f)) {
            level().addParticle(ParticleTypes.DRIPPING_WATER, x, getY() + 0.25, z, 0, 0, 0);
        }
    }

    @SuppressWarnings("deprecation") // vanilla fluid heights; behaves the same on both loaders
    private void tickMovement(ServerLevel level, CorpseRecord record) {
        boolean water = getFluidHeight(FluidTags.WATER) > 0;
        boolean lava = getFluidHeight(FluidTags.LAVA) > 0;
        Vec3 v = getDeltaMovement();
        BodyEnvironment env;
        if (water || lava) {
            env = lava ? BodyEnvironment.LAVA : BodyEnvironment.WATER;
            if (floatAnchor == null) {
                floatAnchor = position();
            }
            double depth = getFluidHeight(lava ? FluidTags.LAVA : FluidTags.WATER);
            // Rise until the body sits just under the surface; lava keeps it a little higher so it stays selectable.
            double target = lava ? 0.15 : 0.3;
            double vy = depth > target ? Math.min(v.y + 0.005, MAX_RISE) : v.y * 0.5 - 0.002;
            Vec3 flow = flowAt(level, blockPosition());
            double vx = flow.x * DRIFT_SPEED;
            double vz = flow.z * DRIFT_SPEED;
            Vec3 next = position().add(vx, 0, vz);
            if (horizontalDistance(next, floatAnchor) > MAX_DRIFT) {
                vx = 0;
                vz = 0;
            }
            v = new Vec3(vx, vy, vz);
        } else {
            env = onGround() ? BodyEnvironment.GROUND : BodyEnvironment.FALLING;
            floatAnchor = null;
            v = new Vec3(0, onGround() ? 0 : Math.max(v.y - 0.04, -MAX_FALL), 0);
        }
        if (v.lengthSqr() > 1.0e-7) {
            setDeltaMovement(v);
            move(MoverType.SELF, v);
            if (getY() < level.getMinBuildHeight() + 1) {
                setPos(getX(), level.getMinBuildHeight() + 1, getZ());
                setDeltaMovement(Vec3.ZERO);
            }
        } else {
            setDeltaMovement(Vec3.ZERO);
        }
        if (env != record.environment && env != BodyEnvironment.FALLING) {
            record.environment = env;
            record.environmentSince = level.getGameTime();
            entityData.set(DATA_ENV, (byte) env.ordinal());
            entityData.set(DATA_ENV_SINCE, record.environmentSince);
        }
        if (position().distanceToSqr(record.anchor) > 0.01) {
            record.anchor = position();
            record.dimension = level.dimension();
            CorpseStore.get(level.getServer()).markDirty(record);
        }
    }

    private static Vec3 flowAt(ServerLevel level, BlockPos pos) {
        FluidState fluid = level.getFluidState(pos);
        return fluid.isEmpty() ? Vec3.ZERO : fluid.getFlow(level, pos);
    }

    private static double horizontalDistance(Vec3 a, Vec3 b) {
        double dx = a.x - b.x;
        double dz = a.z - b.z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    /** A falling block landing on the body buries it. Items are never touched. */
    private void checkBuried(ServerLevel level, CorpseRecord record) {
        if (level.noCollision(this, getBoundingBox().deflate(0.1))) {
            return;
        }
        record.burialAnchor = blockPosition();
        record.environment = BodyEnvironment.BURIED;
        record.environmentSince = level.getGameTime();
        entityData.set(DATA_ENV, (byte) BodyEnvironment.BURIED.ordinal());
        entityData.set(DATA_ENV_SINCE, record.environmentSince);
        entityData.set(DATA_BURIAL, Optional.of(record.burialAnchor));
        placeMarker(level, record);
        CorpseStore.get(level.getServer()).markDirty(record);
    }

    private void tickBurial(ServerLevel level, CorpseRecord record) {
        BlockPos anchor = record.burialAnchor;
        if (anchor == null) {
            setFlag(FLAG_MARKER, false);
            return;
        }
        Vec3 bodyPos = Vec3.atBottomCenterOf(anchor);
        if (level.noCollision(boxAt(bodyPos).deflate(0.1))) {
            // Pile removed: back to a normal body at the burial spot, then ordinary falling/fluid rules.
            record.burialAnchor = null;
            record.environment = BodyEnvironment.GROUND;
            record.environmentSince = level.getGameTime();
            setPos(bodyPos);
            setFlag(FLAG_MARKER, false);
            entityData.set(DATA_BURIAL, Optional.empty());
            entityData.set(DATA_ENV, (byte) BodyEnvironment.GROUND.ordinal());
            entityData.set(DATA_ENV_SINCE, record.environmentSince);
            record.anchor = bodyPos;
            CorpseStore.get(level.getServer()).markDirty(record);
            return;
        }
        if (hasFlag(FLAG_MARKER) && !markerValid(level, position())) {
            placeMarker(level, record);
            CorpseStore.get(level.getServer()).markDirty(record);
        }
    }

    /** Finds a clear, supported spot at most four blocks above the burial anchor; otherwise stays deep-buried. */
    private void placeMarker(ServerLevel level, CorpseRecord record) {
        BlockPos anchor = record.burialAnchor;
        if (anchor == null) {
            return;
        }
        for (int dy = 1; dy <= MARKER_SEARCH; dy++) {
            BlockPos p = anchor.above(dy);
            if (!level.isLoaded(p)) {
                break;
            }
            Vec3 pos = Vec3.atBottomCenterOf(p);
            if (markerValid(level, pos)) {
                setPos(pos);
                setFlag(FLAG_MARKER, true);
                record.anchor = pos;
                return;
            }
        }
        setPos(Vec3.atBottomCenterOf(anchor));
        setFlag(FLAG_MARKER, false);
        record.anchor = position();
    }

    private static boolean markerValid(ServerLevel level, Vec3 pos) {
        AABB box = boxAt(pos);
        return level.noCollision(box) && !level.containsAnyLiquid(box) && !level.noCollision(box.move(0, -0.2, 0).setMaxY(pos.y));
    }

    private @Nullable CorpseRecord record(MinecraftServer server) {
        UUID id = corpseId();
        CorpseStore store = CorpseStore.getIfOpen(server);
        return id == null || store == null ? null : store.get(id);
    }

    private static boolean isLiveEntity(MinecraftServer server, UUID id) {
        for (ServerLevel l : server.getAllLevels()) {
            Entity e = l.getEntity(id);
            if (e != null && e.isAlive()) {
                return true;
            }
        }
        return false;
    }

    // ---- interaction ----

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) {
            // One action per click: the main hand handles it, so the off-hand callback never repeats it.
            return InteractionResult.PASS;
        }
        if (!(player instanceof ServerPlayer sp) || !(level() instanceof ServerLevel level)) {
            return InteractionResult.SUCCESS;
        }
        CorpseRecord record = record(level.getServer());
        if (record == null || !record.isActive()) {
            return InteractionResult.SUCCESS;
        }
        if (!RecoveryService.mayAccess(sp, record)) {
            sp.displayClientMessage(Component.translatable("laidtorest.access.denied", record.ownerName), true);
            return InteractionResult.SUCCESS;
        }
        if (!withinReach(sp)) {
            return InteractionResult.SUCCESS;
        }
        if (hasFlag(FLAG_MARKER) && !LaidToRest.config().burialMarkerAccess()) {
            sp.displayClientMessage(Component.translatable("laidtorest.marker.dig"), true);
            return InteractionResult.SUCCESS;
        }
        if (sp.isSecondaryUseActive()) {
            long now = level.getGameTime();
            Long last = LAST_QUICK.put(sp.getUUID(), now);
            if (last != null && now - last < 5) {
                return InteractionResult.SUCCESS;
            }
            RecoveryResult result = RecoveryService.recover(sp, record);
            sp.displayClientMessage(result.message(), true);
            if (result.movedStacks() > 0) {
                level.playSound(null, getX(), getY(), getZ(), result.completed() ? SoundEvents.ARMOR_EQUIP_GENERIC.value() : SoundEvents.ITEM_PICKUP,
                    SoundSource.PLAYERS, 0.6f, 1.0f);
            }
            return InteractionResult.SUCCESS;
        }
        sp.openMenu(new SimpleMenuProvider((id, inv, p) -> new CorpseMenu(id, inv, record, this, sp),
            Component.translatable("laidtorest.menu.title", record.ownerName)));
        return InteractionResult.SUCCESS;
    }

    public boolean withinReach(Player player) {
        double reach = LaidToRest.config().reach() + 1.0;
        return player.level() == level() && getBoundingBox().distanceToSqr(player.getEyePosition()) <= reach * reach;
    }

    /** Keeps the visible body in step with custody: shown armor disappears as it is recovered. */
    public static void onRecordChanged(MinecraftServer server, CorpseRecord record) {
        CorpseStore store = CorpseStore.getIfOpen(server);
        UUID projection = store == null ? null : store.projection(record.id);
        ServerLevel level = server.getLevel(record.dimension);
        if (projection != null && level != null && level.getEntity(projection) instanceof CorpseEntity body) {
            body.syncFromRecord(record);
        }
    }

    public static void forgetPlayer(UUID player) {
        LAST_QUICK.remove(player);
    }

    // ---- behavior as an inert object ----

    @Override
    public boolean hurt(DamageSource source, float damage) {
        return false;
    }

    @Override
    public boolean isPickable() {
        return !isRemoved();
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    @SuppressWarnings("deprecation")
    public boolean isPushedByFluid() {
        return false;
    }

    @Override
    public boolean canBeHitByProjectile() {
        return false;
    }

    @Override
    public boolean isAttackable() {
        return true;
    }

    /** Punching never damages a body; an empty one breaks apart after a few hits. */
    @Override
    public boolean skipAttackInteraction(Entity source) {
        if (!(source instanceof ServerPlayer player) || !(level() instanceof ServerLevel level)) {
            return true;
        }
        CorpseRecord record = record(level.getServer());
        if (record != null && record.hasOutstanding()) {
            if (RecoveryService.mayAccess(player, record)) {
                player.displayClientMessage(Component.translatable("laidtorest.punch.full", record.outstandingStacks()), true);
            }
            return true;
        }
        long now = level.getGameTime();
        punches = now - lastPunch > 60 ? 1 : punches + 1;
        lastPunch = now;
        level.playSound(null, getX(), getY(), getZ(), SoundEvents.ARMOR_STAND_HIT, SoundSource.PLAYERS, 0.8f, 0.8f + 0.1f * punches);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, level.getBlockState(blockPosition().below())),
            getX(), getY() + 0.1, getZ(), 4 + punches * 4, 0.4, 0.05, 0.4, 0.05);
        if (punches >= PUNCHES_TO_CLEAR) {
            crumble(level, record);
        }
        return true;
    }

    private void crumble(ServerLevel level, @Nullable CorpseRecord record) {
        level.playSound(null, getX(), getY(), getZ(), SoundEvents.ARMOR_STAND_BREAK, SoundSource.PLAYERS, 0.8f, 0.9f);
        level.sendParticles(ParticleTypes.POOF, getX(), getY() + 0.2, getZ(), 12, 0.4, 0.1, 0.4, 0.02);
        if (record != null) {
            CorpseStore.get(level.getServer()).complete(record);
        }
        discard();
    }

    private static float decayAt(int emptyTicks) {
        return Math.min(1f, emptyTicks / (LaidToRest.config().emptyBodySeconds() * 20f));
    }

    /** How far an emptied body has decayed, from 0 to 1. */
    public float decay() {
        return entityData.get(DATA_DECAY);
    }

    @Override
    public boolean isIgnoringBlockTriggers() {
        return true;
    }

    @Override
    public PushReaction getPistonPushReaction() {
        return PushReaction.IGNORE;
    }

    @Override
    public boolean canUsePortal(boolean ignorePassenger) {
        return false;
    }

    @Override
    public boolean displayFireAnimation() {
        return false;
    }

    @Override
    public boolean dampensVibrations() {
        return true;
    }

    @Override
    protected void onBelowWorld() {
        // Never discard: custody lives in the record, and movement clamps above the floor.
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(1.6, 0.6, 1.6);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 96 * 96;
    }

    @Override
    public void remove(RemovalReason reason) {
        if (level() instanceof ServerLevel level && corpseId() != null) {
            CorpseStore store = CorpseStore.getIfOpen(level.getServer());
            if (store != null) {
                store.releaseProjection(corpseId, getUUID());
            }
        }
        super.remove(reason);
    }

    // ---- save ----

    @Override
    protected void readAdditionalSaveData(CompoundTag input) {
        corpseId = read(input, "corpse", UUIDUtil.CODEC);
        floatAnchor = read(input, "float_anchor", Vec3.CODEC);
        emptyTicks = input.getInt("empty_ticks");
        entityData.set(DATA_DECAY, decayAt(emptyTicks));
        if (corpseId != null) {
            entityData.set(DATA_CORPSE_ID, corpseId.toString());
        }
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag output) {
        if (corpseId != null) {
            output.put("corpse", UUIDUtil.CODEC.encodeStart(NbtOps.INSTANCE, corpseId).getOrThrow());
        }
        if (floatAnchor != null) {
            output.put("float_anchor", Vec3.CODEC.encodeStart(NbtOps.INSTANCE, floatAnchor).getOrThrow());
        }
        if (emptyTicks > 0) {
            output.putInt("empty_ticks", emptyTicks);
        }
    }

    private static <T> @Nullable T read(CompoundTag tag, String key, com.mojang.serialization.Codec<T> codec) {
        Tag value = tag.get(key);
        return value == null ? null : codec.parse(NbtOps.INSTANCE, value).result().orElse(null);
    }
}
