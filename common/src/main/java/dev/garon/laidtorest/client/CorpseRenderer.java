package dev.garon.laidtorest.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.garon.laidtorest.client.scene.SceneDecals;
import dev.garon.laidtorest.client.scene.ScenePainter;
import dev.garon.laidtorest.client.scene.SceneTextures;
import dev.garon.laidtorest.client.scene.SkinLayout;
import dev.garon.laidtorest.compat.ClientCompat;
import dev.garon.laidtorest.compat.CorpseRendererBase;
import dev.garon.laidtorest.corpse.BodyEnvironment;
import dev.garon.laidtorest.corpse.BodyPose;
import dev.garon.laidtorest.corpse.CorpseEntity;
import dev.garon.laidtorest.corpse.SceneCause;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartNames;
import net.minecraft.client.renderer.PlayerSkinRenderCache;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.ArmorModelSet;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.layers.EquipmentLayerRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.EquipmentAssetManager;
import net.minecraft.client.resources.model.EquipmentClientInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.phys.AABB;

/** Draws the posed body with its death scene, decals and props, or an arm above a shallow burial. */
public class CorpseRenderer extends CorpseRendererBase {
    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.HEAD};
    private static final int DECAYED = 0xFFA9B39C;
    private static final Identifier SKELETON = Identifier.withDefaultNamespace("textures/entity/skeleton/skeleton.png");
    private static final Identifier ARROW = Identifier.withDefaultNamespace("textures/entity/projectiles/arrow.png");
    private static final Identifier TRIDENT_TEXTURE = Identifier.withDefaultNamespace("textures/entity/trident/trident.png");
    private static final Identifier STINGER = Identifier.withDefaultNamespace("textures/entity/bee/bee_stinger.png");
    private static final int COOL_TICKS = 1200;
    private static final int DRY_TICKS = 6000;
    private static final int FREEZE_TICKS = 2400;
    private static final int STAGES = 6;
    private static final int MAX_ARROWS = 6;
    private static final int DECAL_RECHECK_TICKS = 20;

    private final CorpseBodyModel wide;
    private final CorpseBodyModel slim;
    private final CorpseBodyModel skeleton;
    private final ArmorModelSet<CorpseBodyModel> wideArmor;
    private final ArmorModelSet<CorpseBodyModel> slimArmor;
    private final ModelPart arrow;
    private final ModelPart stinger;
    private final ModelPart trident;
    private final ModelPart wideMarkerArm;
    private final ModelPart slimMarkerArm;
    private final PlayerSkinRenderCache skins;
    private final EquipmentLayerRenderer equipment;
    private final EquipmentAssetManager equipmentAssets;
    private final ItemModelResolver items;
    // Created on first use: item components aren't bound yet when NeoForge builds entity renderers.
    private ItemStack kelp = ItemStack.EMPTY;
    private ItemStack dripstone = ItemStack.EMPTY;

    public CorpseRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.wide = new CorpseBodyModel(context.bakeLayer(ModelLayers.PLAYER));
        this.slim = new CorpseBodyModel(context.bakeLayer(ModelLayers.PLAYER_SLIM));
        this.skeleton = new CorpseBodyModel(context.bakeLayer(ModelLayers.SKELETON));
        this.wideArmor = ArmorModelSet.bake(ModelLayers.PLAYER_ARMOR, context.getModelSet(), CorpseBodyModel::new);
        this.slimArmor = ArmorModelSet.bake(ModelLayers.PLAYER_SLIM_ARMOR, context.getModelSet(), CorpseBodyModel::new);
        this.arrow = context.bakeLayer(ModelLayers.ARROW);
        this.stinger = context.bakeLayer(ModelLayers.BEE_STINGER);
        this.trident = context.bakeLayer(ModelLayers.TRIDENT);
        this.wideMarkerArm = context.bakeLayer(ModelLayers.PLAYER).getChild(PartNames.RIGHT_ARM);
        this.slimMarkerArm = context.bakeLayer(ModelLayers.PLAYER_SLIM).getChild(PartNames.RIGHT_ARM);
        this.skins = context.getPlayerSkinRenderCache();
        this.equipment = context.getEquipmentRenderer();
        this.equipmentAssets = context.getEquipmentAssets();
        this.items = context.getItemModelResolver();
    }

    @Override
    public CorpseRenderState createRenderState() {
        return new CorpseRenderState();
    }

    @Override
    public void extractRenderState(CorpseEntity entity, CorpseRenderState state, float partialTicks) {
        super.extractRenderState(entity, state, partialTicks);
        state.profile = entity.profile();
        state.pose = entity.bodyPose();
        state.cause = entity.cause();
        state.environment = entity.environment();
        state.bodyYaw = entity.bodyYaw();
        state.damageYaw = entity.damageYaw();
        state.seed = entity.seed();
        long now = entity.level().getGameTime();
        state.deathAge = Math.max(0, now - entity.deathGameTime());
        state.environmentAge = Math.max(0, now - entity.environmentSince());
        state.skeleton = entity.hasFlag(CorpseEntity.FLAG_SKELETON);
        state.decay = entity.decay();
        state.marker = entity.hasFlag(CorpseEntity.FLAG_MARKER);
        state.faceDown = state.pose == BodyPose.IMPACT || state.pose == BodyPose.FLOAT && state.cause == SceneCause.DROWNING;
        state.projectiles = Math.min(entity.projectileCount(), MAX_ARROWS);
        boolean floating = state.environment == BodyEnvironment.WATER || state.environment == BodyEnvironment.LAVA;
        state.bob = floating && !ClientSettings.reducedMotion() ? (float) Math.sin((entity.tickCount + partialTicks) * 0.08) * 0.025f : 0f;
        state.headEquipment = entity.shownEquipment(EquipmentSlot.HEAD);
        state.chestEquipment = entity.shownEquipment(EquipmentSlot.CHEST);
        state.legsEquipment = entity.shownEquipment(EquipmentSlot.LEGS);
        state.feetEquipment = entity.shownEquipment(EquipmentSlot.FEET);
        state.mainArm = HumanoidArm.RIGHT;
        state.rightHandItemStack = entity.shownEquipment(EquipmentSlot.MAINHAND);
        state.leftHandItemStack = entity.shownEquipment(EquipmentSlot.OFFHAND);
        items.updateForNonLiving(state.rightHandItemState, state.rightHandItemStack, ItemDisplayContext.NONE, entity);
        items.updateForNonLiving(state.leftHandItemState, state.leftHandItemStack, ItemDisplayContext.NONE, entity);

        state.scenes = ClientSettings.deathScenes() && !state.skeleton;
        extractDecalSupport(entity, state);
        state.wetness = wetness(state);
        state.rolledHelmet = state.scenes && state.cause == SceneCause.FALL && !state.headEquipment.isEmpty();
        if (kelp.isEmpty()) {
            kelp = new ItemStack(Items.KELP);
            dripstone = new ItemStack(Items.POINTED_DRIPSTONE);
        }
        items.updateForNonLiving(state.kelpItem, state.scenes && state.wetness > 0.3f ? kelp : ItemStack.EMPTY,
            ItemDisplayContext.NONE, entity);
        items.updateForNonLiving(state.helmetItem, state.rolledHelmet ? state.headEquipment : ItemStack.EMPTY, ItemDisplayContext.NONE, entity);
        items.updateForNonLiving(state.spikeItem, state.scenes && state.cause == SceneCause.IMPALED ? dripstone
            : ItemStack.EMPTY, ItemDisplayContext.NONE, entity);
    }

    /** Marks which nearby block tops are level with the body, so decals never hang over edges. */
    private static void extractDecalSupport(CorpseEntity entity, CorpseRenderState state) {
        if (!state.scenes || state.environment != BodyEnvironment.GROUND) {
            Arrays.fill(state.decalSupport, false);
            return;
        }
        int bx = Mth.floor(entity.getX());
        int bz = Mth.floor(entity.getZ());
        state.decalOriginX = (float) (bx - entity.getX());
        state.decalOriginZ = (float) (bz - entity.getZ());
        // Terrain under a resting body rarely changes; re-check about once a second, or when it moves.
        long cell = BlockPos.asLong(bx, Mth.floor(entity.getY() * 16), bz);
        if (entity.decalCell != cell || entity.tickCount - entity.decalCheckedTick >= DECAL_RECHECK_TICKS) {
            entity.decalMask = supportMask(entity, bx, bz);
            entity.decalCell = cell;
            entity.decalCheckedTick = entity.tickCount;
        }
        for (int i = 0; i < state.decalSupport.length; i++) {
            state.decalSupport[i] = (entity.decalMask & (1 << i)) != 0;
        }
    }

    private static int supportMask(CorpseEntity entity, int bx, int bz) {
        var level = entity.level();
        double y = entity.getY();
        int below = Mth.floor(y - 0.01);
        int mask = 0;
        for (int dz = -2; dz <= 2; dz++) {
            for (int dx = -2; dx <= 2; dx++) {
                BlockPos pos = new BlockPos(bx + dx, below, bz + dz);
                var state = level.getBlockState(pos);
                var shape = state.getCollisionShape(level, pos);
                boolean flushTop = !shape.isEmpty() && Math.abs(pos.getY() + shape.max(Direction.Axis.Y) - y) < 0.07
                    && state.isFaceSturdy(level, pos, Direction.UP);
                if (flushTop && level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()) {
                    mask |= 1 << ((dz + 2) * 5 + dx + 2);
                }
            }
        }
        return mask;
    }

    private static float wetness(CorpseRenderState state) {
        if (state.environment == BodyEnvironment.WATER) {
            return 1f;
        }
        if (state.cause == SceneCause.DROWNING && state.environment != BodyEnvironment.LAVA) {
            // Dries once out of the water; environment age counts from when it left.
            return Math.clamp(1f - state.environmentAge / (float) DRY_TICKS, 0f, 1f);
        }
        return 0f;
    }

    private ScenePainter.Params params(CorpseRenderState state, boolean armor) {
        float yaw = state.bodyYaw * Mth.DEG_TO_RAD;
        float src = state.damageYaw * Mth.DEG_TO_RAD;
        float toX = -Mth.sin(src);
        float toZ = Mth.cos(src);
        float along = -(toX * -Mth.sin(yaw) + toZ * Mth.cos(yaw));
        float across = -(toX * Mth.cos(yaw) + toZ * Mth.sin(yaw));
        float cooled = stage(state.deathAge / (float) COOL_TICKS);
        float frost = state.cause == SceneCause.FREEZING ? stage(0.35f + state.deathAge / (float) FREEZE_TICKS) : 0f;
        return new ScenePainter.Params(state.cause, state.faceDown ? SkinLayout.Face.FRONT : SkinLayout.Face.BACK,
            Math.round(along * 2) / 2f, Math.round(across * 2) / 2f, state.seed, cooled, stage(state.wetness), frost, armor);
    }

    private static float stage(float t) {
        return Math.round(Math.clamp(t, 0f, 1f) * STAGES) / (float) STAGES;
    }

    @Override
    public void submit(CorpseRenderState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        PlayerSkinRenderCache.RenderInfo skin = skins.getOrDefault(state.profile);
        state.slim = skin.playerSkin().model() == PlayerModelType.SLIM;
        if (state.marker) {
            submitMarker(state, skin, poseStack, collector);
        } else {
            poseStack.pushPose();
            if (state.decay > CorpseEntity.DECAY_SINK) {
                poseStack.translate(0.0, -0.4 * (state.decay - CorpseEntity.DECAY_SINK) / (1 - CorpseEntity.DECAY_SINK), 0.0);
            }
            if (state.scenes && state.environment == BodyEnvironment.GROUND) {
                submitDecal(state, poseStack, collector);
            }
            submitBody(state, skin, poseStack, collector);
            submitDroppedHeld(state, poseStack, collector);
            if (state.scenes) {
                submitProps(state, state.cause == SceneCause.STING ? stinger : arrow, poseStack, collector);
                if (state.cause == SceneCause.TRIDENT) {
                    submitTrident(state, trident, poseStack, collector);
                }
            }
            poseStack.popPose();
        }
        super.submit(state, poseStack, collector, camera);
    }

    private void submitBody(CorpseRenderState state, PlayerSkinRenderCache.RenderInfo skin, PoseStack poseStack, SubmitNodeCollector collector) {
        CorpseBodyModel model = state.skeleton ? skeleton : state.slim ? slim : wide;
        poseStack.pushPose();
        poseStack.translate(0.0, 0.13 + state.bob, 0.0);
        ClientCompat.rotate(poseStack, Axis.YP, 180.0f - state.bodyYaw);
        // Lay the standing model down: face down for impact deaths and the drowned, face up otherwise.
        ClientCompat.rotate(poseStack, Axis.XP, state.faceDown ? -90.0f : 90.0f);
        poseStack.translate(0.0, -1.0, 0.0);
        poseStack.scale(-1.0f, -1.0f, 1.0f);
        poseStack.translate(0.0, -1.501, 0.0);

        RenderType bodyType;
        if (state.skeleton) {
            bodyType = model.renderType(SKELETON);
        } else {
            Identifier treated = state.scenes
                ? SceneTextures.treated(skin.playerSkin().body().texturePath(), state.slim, false, params(state, false))
                : null;
            bodyType = treated != null ? model.renderType(treated) : skin.renderType();
        }
        int tint = state.skeleton ? -1 : ARGB.srgbLerp(Math.min(1f, state.decay / CorpseEntity.DECAY_BONES), -1, DECAYED);
        ClientCompat.submitTintedModel(collector, model, state, poseStack, bodyType, state.lightCoords, OverlayTexture.NO_OVERLAY, tint, state.outlineColor);
        ArmorModelSet<CorpseBodyModel> armor = state.slim ? slimArmor : wideArmor;
        for (EquipmentSlot slot : ARMOR) {
            if (slot == EquipmentSlot.HEAD && state.rolledHelmet) {
                continue;
            }
            submitArmor(state, slot, armor.get(slot), poseStack, collector);
        }
        poseStack.popPose();
    }

    private void submitArmor(CorpseRenderState state, EquipmentSlot slot, CorpseBodyModel model, PoseStack poseStack, SubmitNodeCollector collector) {
        ItemStack stack = switch (slot) {
            case HEAD -> state.headEquipment;
            case CHEST -> state.chestEquipment;
            case LEGS -> state.legsEquipment;
            default -> state.feetEquipment;
        };
        Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
        if (equippable == null || equippable.slot() != slot || equippable.assetId().isEmpty()) {
            return;
        }
        EquipmentClientInfo.LayerType layerType = slot == EquipmentSlot.LEGS
            ? EquipmentClientInfo.LayerType.HUMANOID_LEGGINGS
            : EquipmentClientInfo.LayerType.HUMANOID;
        boolean treat = state.scenes && state.cause != SceneCause.GENERIC && stack.get(DataComponents.TRIM) == null;
        if (!treat || !submitTreatedArmor(state, layerType, equippable, stack, model, poseStack, collector)) {
            equipment.renderLayers(layerType, equippable.assetId().get(), model, state, stack, poseStack, collector, state.lightCoords,
                state.outlineColor);
        }
    }

    /** Same layers vanilla would draw, with each layer texture swapped for its treated copy. False falls back. */
    private boolean submitTreatedArmor(CorpseRenderState state, EquipmentClientInfo.LayerType layerType, Equippable equippable, ItemStack stack,
                                       CorpseBodyModel model, PoseStack poseStack, SubmitNodeCollector collector) {
        List<EquipmentClientInfo.Layer> layers = equipmentAssets.get(equippable.assetId().get()).getLayers(layerType);
        if (layers.isEmpty()) {
            return false;
        }
        Identifier[] textures = new Identifier[layers.size()];
        for (int i = 0; i < layers.size(); i++) {
            textures[i] = SceneTextures.treated(layers.get(i).getTextureLocation(layerType), false, true, params(state, true));
            if (textures[i] == null) {
                return false;
            }
        }
        int dye = DyedItemColor.getOrDefault(stack, 0);
        boolean glint = stack.hasFoil();
        int order = 1;
        for (int i = 0; i < layers.size(); i++) {
            EquipmentClientInfo.Layer layer = layers.get(i);
            int color = layer.dyeable().map(d -> dye != 0 ? dye : d.colorWhenUndyed().map(ARGB::opaque).orElse(0)).orElse(-1);
            if (color == 0) {
                continue;
            }
            RenderType type = ClientCompat.armorType(textures[i], glint);
            ClientCompat.submitTintedModel(collector.order(order++), model, state, poseStack, type, state.lightCoords, OverlayTexture.NO_OVERLAY, color,
                state.outlineColor);
            RenderType glintPass = ClientCompat.armorGlintPass(glint);
            if (glintPass != null) {
                ClientCompat.submitTintedModel(collector.order(order++), model, state, poseStack, glintPass, state.lightCoords, OverlayTexture.NO_OVERLAY,
                    color, state.outlineColor);
            }
            glint = false;
        }
        return true;
    }

    // ---- scene details ----

    private static SceneDecals.Kind decalKind(CorpseRenderState state) {
        return switch (state.cause) {
            case LAVA, FIRE -> SceneDecals.Kind.ASH;
            case EXPLOSION -> SceneDecals.Kind.SCORCH;
            case FALL, CRUSHED -> SceneDecals.Kind.DUST;
            case SONIC -> SceneDecals.Kind.SCULK;
            case MACE -> SceneDecals.Kind.CRATER;
            default -> state.wetness > 0.05f ? SceneDecals.Kind.DAMP : null;
        };
    }

    private static void submitDecal(CorpseRenderState state, PoseStack poseStack, SubmitNodeCollector collector) {
        SceneDecals.Kind kind = decalKind(state);
        if (kind == null) {
            return;
        }
        Identifier texture = SceneDecals.texture(kind, state.seed);
        int light = state.lightCoords;
        float half = kind == SceneDecals.Kind.DAMP ? 1.1f : 1.3f;
        boolean flipU = (state.seed & 4) != 0;
        boolean flipV = (state.seed & 8) != 0;
        boolean[] support = state.decalSupport.clone();
        float ox = state.decalOriginX;
        float oz = state.decalOriginZ;
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(texture), (pose, buffer) -> {
            float y = 0.015f;
            for (int dz = -2; dz <= 2; dz++) {
                for (int dx = -2; dx <= 2; dx++) {
                    if (!support[(dz + 2) * 5 + dx + 2]) {
                        continue;
                    }
                    // Intersect this block cell with the decal square, in entity-relative coordinates.
                    float x0 = Math.max(ox + dx, -half);
                    float x1 = Math.min(ox + dx + 1, half);
                    float z0 = Math.max(oz + dz, -half);
                    float z1 = Math.min(oz + dz + 1, half);
                    if (x0 >= x1 || z0 >= z1) {
                        continue;
                    }
                    float u0 = uv(x0, half, flipU);
                    float u1 = uv(x1, half, flipU);
                    float v0 = uv(z0, half, flipV);
                    float v1 = uv(z1, half, flipV);
                    vertex(buffer, pose, x0, y, z0, u0, v0, light);
                    vertex(buffer, pose, x0, y, z1, u0, v1, light);
                    vertex(buffer, pose, x1, y, z1, u1, v1, light);
                    vertex(buffer, pose, x1, y, z0, u1, v0, light);
                }
            }
        });
    }

    private static float uv(float coord, float half, boolean flip) {
        float t = (coord + half) / (2 * half);
        return flip ? 1f - t : t;
    }

    private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, float x, float y, float z, float u, float v, int light) {
        buffer.addVertex(pose, x, y, z).setColor(-1).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, 1, 0);
    }

    /** Props in the body's frame (head +Z, right -X); visual only, no pickup or custody. */
    private static void submitProps(CorpseRenderState state, ModelPart stuck, PoseStack poseStack, SubmitNodeCollector collector) {
        poseStack.pushPose();
        poseStack.translate(0.0, state.bob, 0.0);
        ClientCompat.rotate(poseStack, Axis.YP, 180.0f - state.bodyYaw);
        // Lying face up, the head points toward +Z in this frame.
        boolean stings = state.cause == SceneCause.STING;
        RenderType stuckType = RenderTypes.entityCutout(stings ? STINGER : ARROW);
        for (int i = 0; i < state.projectiles; i++) {
            float a = ScenePainter.hash(i, 1, state.seed);
            float b = ScenePainter.hash(i, 2, state.seed);
            poseStack.pushPose();
            // Head buried in the body's upward face, shaft leaning back the way it flew in.
            poseStack.translate(-0.25 + a * 0.5, 0.24, 0.5 - b * 1.15);
            ClientCompat.rotate(poseStack, Axis.YP, ScenePainter.hash(i, 3, state.seed) * 360f);
            ClientCompat.rotate(poseStack, Axis.ZP, -90f + 15f + ScenePainter.hash(i, 4, state.seed) * 30f);
            // Model units are already pixels/16; shift so the tip sits just inside the body.
            if (stings) {
                poseStack.scale(3f, 3f, 3f);
                poseStack.translate(-0.5 / 16.0, 0.0, 0.0);
            } else {
                poseStack.translate(-1.5 / 16.0, 0.0, 0.0);
            }
            stuck.resetPose();
            ClientCompat.submitPart(collector, stuck, poseStack, stuckType, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
            poseStack.popPose();
        }
        if (!state.kelpItem.isEmpty()) {
            // Draped across the chest and one leg rather than held.
            flat(state, state.kelpItem, poseStack, collector, 0.08f, 0.27f, 0.25f, 125f, 0.75f);
            flat(state, state.kelpItem, poseStack, collector, 0.16f, 0.27f, -0.45f, 160f, 0.6f);
        }
        if (!state.spikeItem.isEmpty()) {
            // The broken stalactite tip lies across the chest where it struck.
            flat(state, state.spikeItem, poseStack, collector, 0.05f, 0.36f, 0.25f, 35f + (state.seed & 31), 0.8f);
        }
        if (state.cause == SceneCause.COBWEB) {
            // Web sheets draped over the legs and torso, and one anchoring the feet to the ground.
            Identifier web = SceneDecals.texture(SceneDecals.Kind.WEB, state.seed);
            sheet(state, web, poseStack, collector, 0.0f, 0.37f, -0.45f, 0.55f, 20f);
            sheet(state, web, poseStack, collector, 0.05f, 0.38f, 0.2f, 0.5f, -35f);
            sheet(state, web, poseStack, collector, 0.0f, 0.02f, -1.05f, 0.6f, 50f);
            sheet(state, web, poseStack, collector, -0.5f, 0.3f, 0.15f, 0.4f, 70f);
            sheet(state, web, poseStack, collector, 0.5f, 0.3f, 0.05f, 0.4f, -60f);
            sheet(state, web, poseStack, collector, 0.0f, 0.4f, 0.75f, 0.35f, 10f);
        }
        if (!state.helmetItem.isEmpty()) {
            // The helmet rolled off on impact; it stays in custody, this is only where it's drawn.
            float side = (state.seed & 2) == 0 ? 1f : -1f;
            flat(state, state.helmetItem, poseStack, collector, 0.5f * side, 0.04f, 1.3f, 30f * side, 0.8f);
        }
        poseStack.popPose();
    }

    /** The trident stays planted in the body, prongs in, shaft leaning back. */
    private static void submitTrident(CorpseRenderState state, ModelPart trident, PoseStack poseStack, SubmitNodeCollector collector) {
        poseStack.pushPose();
        poseStack.translate(0.0, state.bob, 0.0);
        ClientCompat.rotate(poseStack, Axis.YP, 180.0f - state.bodyYaw);
        poseStack.translate(0.08, 0.3, 0.2);
        ClientCompat.rotate(poseStack, Axis.YP, (state.seed & 63) * 5f);
        ClientCompat.rotate(poseStack, Axis.ZP, 18f);
        trident.resetPose();
        ClientCompat.submitPart(collector, trident, poseStack, RenderTypes.entityCutout(TRIDENT_TEXTURE), state.lightCoords, OverlayTexture.NO_OVERLAY,
            state.outlineColor);
        poseStack.popPose();
    }

    private static void sheet(CorpseRenderState state, Identifier texture, PoseStack poseStack, SubmitNodeCollector collector, float x, float y,
                              float z, float half, float yaw) {
        int light = state.lightCoords;
        poseStack.pushPose();
        poseStack.translate(x, y, z);
        ClientCompat.rotate(poseStack, Axis.YP, yaw);
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(texture), (pose, buffer) -> {
            vertex(buffer, pose, -half, 0, -half, 0, 0, light);
            vertex(buffer, pose, -half, 0, half, 0, 1, light);
            vertex(buffer, pose, half, 0, half, 1, 1, light);
            vertex(buffer, pose, half, 0, -half, 1, 0, light);
        });
        poseStack.popPose();
    }

    /** Held items fell from the hands and lie flat beside them. */
    private static void submitDroppedHeld(CorpseRenderState state, PoseStack poseStack, SubmitNodeCollector collector) {
        poseStack.pushPose();
        poseStack.translate(0.0, state.bob, 0.0);
        ClientCompat.rotate(poseStack, Axis.YP, 180.0f - state.bodyYaw);
        if (!state.rightHandItemState.isEmpty()) {
            flat(state, state.rightHandItemState, poseStack, collector, -0.62f, 0.03f, 0.05f, 60f + (state.seed & 31), 0.75f);
        }
        if (!state.leftHandItemState.isEmpty()) {
            flat(state, state.leftHandItemState, poseStack, collector, 0.62f, 0.03f, 0.1f, -50f - (state.seed & 31), 0.75f);
        }
        poseStack.popPose();
    }

    private static void flat(CorpseRenderState state, ItemStackRenderState item, PoseStack poseStack, SubmitNodeCollector collector, float x, float y,
                             float z, float yaw, float scale) {
        poseStack.pushPose();
        poseStack.translate(x, y, z);
        ClientCompat.rotate(poseStack, Axis.YP, yaw);
        // Face up, so the lit front of the item sprite is the side you see.
        ClientCompat.rotate(poseStack, Axis.XP, -90f);
        poseStack.scale(scale, scale, scale);
        item.submit(poseStack, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
        poseStack.popPose();
    }

    /** A shallow burial shows one arm reaching out of the pile at the marker spot. */
    private void submitMarker(CorpseRenderState state, PlayerSkinRenderCache.RenderInfo skin, PoseStack poseStack, SubmitNodeCollector collector) {
        ModelPart arm = state.slim ? slimMarkerArm : wideMarkerArm;
        arm.resetPose();
        arm.x = 0;
        arm.y = 0;
        arm.z = 0;
        float tilt = (((state.seed >>> 20) & 31) - 15) * 1.2f;
        poseStack.pushPose();
        ClientCompat.rotate(poseStack, Axis.YP, 180.0f - state.bodyYaw);
        // Unflipped model space puts the hand at the top; the shoulder sits under the surface.
        poseStack.translate(0.0, -0.3, 0.0);
        ClientCompat.rotate(poseStack, Axis.ZP, tilt);
        ClientCompat.rotate(poseStack, Axis.XP, -tilt * 0.6f);
        ClientCompat.submitPart(collector, arm, poseStack, skin.renderType(), state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
        poseStack.popPose();
    }

    @Override
    protected AABB cullingBox(CorpseEntity entity, float partialTicks) {
        return entity.getBoundingBox().inflate(1.6, 0.6, 1.6);
    }

}
