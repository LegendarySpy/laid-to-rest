package dev.garon.laidtorest.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.garon.laidtorest.client.scene.SceneDecals;
import dev.garon.laidtorest.client.scene.ScenePainter;
import dev.garon.laidtorest.client.scene.SceneTextures;
import dev.garon.laidtorest.client.scene.SkinLayout;
import dev.garon.laidtorest.corpse.BodyEnvironment;
import dev.garon.laidtorest.corpse.BodyPose;
import dev.garon.laidtorest.corpse.CorpseEntity;
import dev.garon.laidtorest.corpse.SceneCause;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.TridentModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartNames;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.armortrim.ArmorTrim;
import net.minecraft.world.item.component.DyedItemColor;

/** Draws the posed body with its death scene, decals and props, or an arm above a shallow burial. */
public class CorpseRenderer extends EntityRenderer<CorpseEntity> {
    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.HEAD};
    private static final int DECAYED = 0xFFA9B39C;
    private static final ResourceLocation SKELETON = ResourceLocation.withDefaultNamespace("textures/entity/skeleton/skeleton.png");
    private static final ResourceLocation ARROW = ResourceLocation.withDefaultNamespace("textures/entity/projectiles/arrow.png");
    private static final ResourceLocation TRIDENT_TEXTURE = ResourceLocation.withDefaultNamespace("textures/entity/trident.png");
    private static final ResourceLocation STINGER = ResourceLocation.withDefaultNamespace("textures/entity/bee/bee_stinger.png");
    private static final int COOL_TICKS = 1200;
    private static final int DRY_TICKS = 6000;
    private static final int FREEZE_TICKS = 2400;
    private static final int STAGES = 6;
    private static final int MAX_ARROWS = 6;
    private static final int DECAL_RECHECK_TICKS = 20;

    private final CorpseBodyModel wide;
    private final CorpseBodyModel slim;
    private final CorpseBodyModel skeleton;
    private final CorpseBodyModel wideInner;
    private final CorpseBodyModel wideOuter;
    private final CorpseBodyModel slimInner;
    private final CorpseBodyModel slimOuter;
    private final TridentModel trident;
    private final ModelPart wideMarkerArm;
    private final ModelPart slimMarkerArm;
    private final ItemRenderer items;
    private final TextureAtlas trimAtlas;
    private final CorpseRenderState state = new CorpseRenderState();
    // Created on first use: item components aren't bound yet when NeoForge builds entity renderers.
    private ItemStack kelp = ItemStack.EMPTY;
    private ItemStack dripstone = ItemStack.EMPTY;

    public CorpseRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.wide = new CorpseBodyModel(context.bakeLayer(ModelLayers.PLAYER));
        this.slim = new CorpseBodyModel(context.bakeLayer(ModelLayers.PLAYER_SLIM));
        this.skeleton = new CorpseBodyModel(context.bakeLayer(ModelLayers.SKELETON));
        this.wideInner = new CorpseBodyModel(context.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR));
        this.wideOuter = new CorpseBodyModel(context.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR));
        this.slimInner = new CorpseBodyModel(context.bakeLayer(ModelLayers.PLAYER_SLIM_INNER_ARMOR));
        this.slimOuter = new CorpseBodyModel(context.bakeLayer(ModelLayers.PLAYER_SLIM_OUTER_ARMOR));
        this.trident = new TridentModel(context.bakeLayer(ModelLayers.TRIDENT));
        this.wideMarkerArm = context.bakeLayer(ModelLayers.PLAYER).getChild(PartNames.RIGHT_ARM);
        this.slimMarkerArm = context.bakeLayer(ModelLayers.PLAYER_SLIM).getChild(PartNames.RIGHT_ARM);
        this.items = context.getItemRenderer();
        this.trimAtlas = context.getModelManager().getAtlas(Sheets.ARMOR_TRIMS_SHEET);
    }

    @Override
    public ResourceLocation getTextureLocation(CorpseEntity entity) {
        return SKELETON;
    }

    private static PlayerSkin skinOf(CorpseRenderState s) {
        return Minecraft.getInstance().getSkinManager().getInsecureSkin(s.profile.gameProfile());
    }

    private void extract(CorpseEntity entity, float partialTicks, int light) {
        CorpseRenderState state = this.state;
        state.level = entity.level();
        state.lightCoords = light;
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
        state.rightHandItem = entity.shownEquipment(EquipmentSlot.MAINHAND);
        state.leftHandItem = entity.shownEquipment(EquipmentSlot.OFFHAND);

        state.scenes = ClientSettings.deathScenes() && !state.skeleton;
        extractDecalSupport(entity, state);
        state.wetness = wetness(state);
        state.rolledHelmet = state.scenes && state.cause == SceneCause.FALL && !state.headEquipment.isEmpty();
        if (kelp.isEmpty()) {
            kelp = new ItemStack(Items.KELP);
            dripstone = new ItemStack(Items.POINTED_DRIPSTONE);
        }
        state.kelpItem = state.scenes && state.wetness > 0.3f ? kelp : ItemStack.EMPTY;
        state.helmetItem = state.rolledHelmet ? state.headEquipment : ItemStack.EMPTY;
        state.spikeItem = state.scenes && state.cause == SceneCause.IMPALED ? dripstone : ItemStack.EMPTY;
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
                var blockState = level.getBlockState(pos);
                var shape = blockState.getCollisionShape(level, pos);
                boolean flushTop = !shape.isEmpty() && Math.abs(pos.getY() + shape.max(Direction.Axis.Y) - y) < 0.07
                    && blockState.isFaceSturdy(level, pos, Direction.UP);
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
            return Mth.clamp(1f - state.environmentAge / (float) DRY_TICKS, 0f, 1f);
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
        return Math.round(Mth.clamp(t, 0f, 1f) * STAGES) / (float) STAGES;
    }

    @Override
    public void render(CorpseEntity entity, float entityYaw, float partialTicks, PoseStack poseStack, MultiBufferSource buffers, int light) {
        extract(entity, partialTicks, light);
        CorpseRenderState state = this.state;
        PlayerSkin skin = skinOf(state);
        state.slim = skin.model() == PlayerSkin.Model.SLIM;
        if (state.marker) {
            submitMarker(state, skin, poseStack, buffers);
        } else {
            poseStack.pushPose();
            if (state.decay > CorpseEntity.DECAY_SINK) {
                poseStack.translate(0.0, -0.4 * (state.decay - CorpseEntity.DECAY_SINK) / (1 - CorpseEntity.DECAY_SINK), 0.0);
            }
            if (state.scenes && state.environment == BodyEnvironment.GROUND) {
                submitDecal(state, poseStack, buffers);
            }
            submitBody(state, skin, poseStack, buffers);
            submitDroppedHeld(state, poseStack, buffers);
            if (state.scenes) {
                submitProps(state, state.cause == SceneCause.STING, poseStack, buffers);
                if (state.cause == SceneCause.TRIDENT) {
                    submitTrident(state, poseStack, buffers);
                }
            }
            poseStack.popPose();
        }
        super.render(entity, entityYaw, partialTicks, poseStack, buffers, light);
    }

    private void submitBody(CorpseRenderState state, PlayerSkin skin, PoseStack poseStack, MultiBufferSource buffers) {
        CorpseBodyModel model = state.skeleton ? skeleton : state.slim ? slim : wide;
        poseStack.pushPose();
        poseStack.translate(0.0, 0.13 + state.bob, 0.0);
        poseStack.mulPose(Axis.YP.rotationDegrees(180.0f - state.bodyYaw));
        // Lay the standing model down: face down for impact deaths and the drowned, face up otherwise.
        poseStack.mulPose(Axis.XP.rotationDegrees(state.faceDown ? -90.0f : 90.0f));
        poseStack.translate(0.0, -1.0, 0.0);
        poseStack.scale(-1.0f, -1.0f, 1.0f);
        poseStack.translate(0.0, -1.501, 0.0);

        ResourceLocation texture;
        if (state.skeleton) {
            texture = SKELETON;
        } else {
            ResourceLocation treated = state.scenes
                ? SceneTextures.treated(skin.texture(), state.slim, false, params(state, false))
                : null;
            texture = treated != null ? treated : skin.texture();
        }
        model.pose(state);
        model.setAllVisible(true);
        int tint = state.skeleton ? -1 : FastColor.ARGB32.lerp(Math.min(1f, state.decay / CorpseEntity.DECAY_BONES), -1, DECAYED);
        model.renderToBuffer(poseStack, buffers.getBuffer(model.renderType(texture)), state.lightCoords, OverlayTexture.NO_OVERLAY, tint);
        for (EquipmentSlot slot : ARMOR) {
            if (slot == EquipmentSlot.HEAD && state.rolledHelmet) {
                continue;
            }
            CorpseBodyModel armorModel = slot == EquipmentSlot.LEGS ? (state.slim ? slimInner : wideInner) : (state.slim ? slimOuter : wideOuter);
            submitArmor(state, slot, armorModel, poseStack, buffers);
        }
        poseStack.popPose();
    }

    private void submitArmor(CorpseRenderState state, EquipmentSlot slot, CorpseBodyModel model, PoseStack poseStack, MultiBufferSource buffers) {
        ItemStack stack = switch (slot) {
            case HEAD -> state.headEquipment;
            case CHEST -> state.chestEquipment;
            case LEGS -> state.legsEquipment;
            default -> state.feetEquipment;
        };
        if (!(stack.getItem() instanceof ArmorItem armorItem) || armorItem.getEquipmentSlot() != slot) {
            return;
        }
        model.pose(state);
        setPartVisibility(model, slot);
        boolean inner = slot == EquipmentSlot.LEGS;
        ArmorMaterial material = armorItem.getMaterial().value();
        ArmorTrim trim = stack.get(DataComponents.TRIM);
        boolean treat = state.scenes && state.cause != SceneCause.GENERIC && trim == null;
        int color = stack.is(ItemTags.DYEABLE) ? FastColor.ARGB32.opaque(DyedItemColor.getOrDefault(stack, -6265536)) : -1;
        for (ArmorMaterial.Layer layer : material.layers()) {
            ResourceLocation texture = layer.texture(inner);
            if (treat) {
                ResourceLocation treated = SceneTextures.treated(texture, false, true, params(state, true));
                if (treated != null) {
                    texture = treated;
                }
            }
            model.renderToBuffer(poseStack, buffers.getBuffer(RenderType.armorCutoutNoCull(texture)), state.lightCoords,
                OverlayTexture.NO_OVERLAY, layer.dyeable() ? color : -1);
        }
        if (trim != null) {
            Holder<ArmorMaterial> holder = armorItem.getMaterial();
            TextureAtlasSprite sprite = trimAtlas.getSprite(inner ? trim.innerTexture(holder) : trim.outerTexture(holder));
            VertexConsumer consumer = sprite.wrap(buffers.getBuffer(Sheets.armorTrimsSheet(trim.pattern().value().decal())));
            model.renderToBuffer(poseStack, consumer, state.lightCoords, OverlayTexture.NO_OVERLAY);
        }
        if (stack.hasFoil()) {
            model.renderToBuffer(poseStack, buffers.getBuffer(RenderType.armorEntityGlint()), state.lightCoords, OverlayTexture.NO_OVERLAY);
        }
    }

    private static void setPartVisibility(CorpseBodyModel model, EquipmentSlot slot) {
        model.setAllVisible(false);
        switch (slot) {
            case HEAD -> {
                model.head.visible = true;
                model.hat.visible = true;
            }
            case CHEST -> {
                model.body.visible = true;
                model.rightArm.visible = true;
                model.leftArm.visible = true;
            }
            case LEGS -> {
                model.body.visible = true;
                model.rightLeg.visible = true;
                model.leftLeg.visible = true;
            }
            default -> {
                model.rightLeg.visible = true;
                model.leftLeg.visible = true;
            }
        }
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

    private static void submitDecal(CorpseRenderState state, PoseStack poseStack, MultiBufferSource buffers) {
        SceneDecals.Kind kind = decalKind(state);
        if (kind == null) {
            return;
        }
        ResourceLocation texture = SceneDecals.texture(kind, state.seed);
        int light = state.lightCoords;
        float half = kind == SceneDecals.Kind.DAMP ? 1.1f : 1.3f;
        boolean flipU = (state.seed & 4) != 0;
        boolean flipV = (state.seed & 8) != 0;
        boolean[] support = state.decalSupport;
        float ox = state.decalOriginX;
        float oz = state.decalOriginZ;
        VertexConsumer buffer = buffers.getBuffer(RenderType.entityTranslucent(texture));
        PoseStack.Pose pose = poseStack.last();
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
    }

    private static float uv(float coord, float half, boolean flip) {
        float t = (coord + half) / (2 * half);
        return flip ? 1f - t : t;
    }

    /** Props in the body's frame (head +Z, right -X); visual only, no pickup or custody. */
    private void submitProps(CorpseRenderState state, boolean stings, PoseStack poseStack, MultiBufferSource buffers) {
        poseStack.pushPose();
        poseStack.translate(0.0, state.bob, 0.0);
        poseStack.mulPose(Axis.YP.rotationDegrees(180.0f - state.bodyYaw));
        // Lying face up, the head points toward +Z in this frame.
        for (int i = 0; i < state.projectiles; i++) {
            float a = ScenePainter.hash(i, 1, state.seed);
            float b = ScenePainter.hash(i, 2, state.seed);
            poseStack.pushPose();
            // Head buried in the body's upward face, shaft leaning back the way it flew in.
            poseStack.translate(-0.25 + a * 0.5, 0.24, 0.5 - b * 1.15);
            poseStack.mulPose(Axis.YP.rotationDegrees(ScenePainter.hash(i, 3, state.seed) * 360f));
            poseStack.mulPose(Axis.ZP.rotationDegrees(-90f + 15f + ScenePainter.hash(i, 4, state.seed) * 30f));
            if (stings) {
                stinger(state, poseStack, buffers);
            } else {
                arrow(state, poseStack, buffers);
            }
            poseStack.popPose();
        }
        if (!state.kelpItem.isEmpty()) {
            // Draped across the chest and one leg rather than held.
            flat(state, state.kelpItem, poseStack, buffers, 0.08f, 0.27f, 0.25f, 125f, 0.75f);
            flat(state, state.kelpItem, poseStack, buffers, 0.16f, 0.27f, -0.45f, 160f, 0.6f);
        }
        if (!state.spikeItem.isEmpty()) {
            // The broken stalactite tip lies across the chest where it struck.
            flat(state, state.spikeItem, poseStack, buffers, 0.05f, 0.36f, 0.25f, 35f + (state.seed & 31), 0.8f);
        }
        if (state.cause == SceneCause.COBWEB) {
            // Web sheets draped over the legs and torso, and one anchoring the feet to the ground.
            ResourceLocation web = SceneDecals.texture(SceneDecals.Kind.WEB, state.seed);
            sheet(state, web, poseStack, buffers, 0.0f, 0.37f, -0.45f, 0.55f, 20f);
            sheet(state, web, poseStack, buffers, 0.05f, 0.38f, 0.2f, 0.5f, -35f);
            sheet(state, web, poseStack, buffers, 0.0f, 0.02f, -1.05f, 0.6f, 50f);
            sheet(state, web, poseStack, buffers, -0.5f, 0.3f, 0.15f, 0.4f, 70f);
            sheet(state, web, poseStack, buffers, 0.5f, 0.3f, 0.05f, 0.4f, -60f);
            sheet(state, web, poseStack, buffers, 0.0f, 0.4f, 0.75f, 0.35f, 10f);
        }
        if (!state.helmetItem.isEmpty()) {
            // The helmet rolled off on impact; it stays in custody, this is only where it's drawn.
            float side = (state.seed & 2) == 0 ? 1f : -1f;
            flat(state, state.helmetItem, poseStack, buffers, 0.5f * side, 0.04f, 1.3f, 30f * side, 0.8f);
        }
        poseStack.popPose();
    }

    /** Same quads vanilla draws for a flying arrow, with the tip a little inside the body. */
    private static void arrow(CorpseRenderState state, PoseStack poseStack, MultiBufferSource buffers) {
        poseStack.pushPose();
        poseStack.mulPose(Axis.XP.rotationDegrees(45.0f));
        poseStack.scale(0.05625f, 0.05625f, 0.05625f);
        poseStack.translate(-5.5f, 0.0f, 0.0f);
        VertexConsumer buffer = buffers.getBuffer(RenderType.entityCutout(ARROW));
        PoseStack.Pose pose = poseStack.last();
        int light = state.lightCoords;
        arrowVertex(pose, buffer, -7, -2, -2, 0.0f, 0.15625f, -1, 0, 0, light);
        arrowVertex(pose, buffer, -7, -2, 2, 0.15625f, 0.15625f, -1, 0, 0, light);
        arrowVertex(pose, buffer, -7, 2, 2, 0.15625f, 0.3125f, -1, 0, 0, light);
        arrowVertex(pose, buffer, -7, 2, -2, 0.0f, 0.3125f, -1, 0, 0, light);
        arrowVertex(pose, buffer, -7, 2, -2, 0.0f, 0.15625f, 1, 0, 0, light);
        arrowVertex(pose, buffer, -7, 2, 2, 0.15625f, 0.15625f, 1, 0, 0, light);
        arrowVertex(pose, buffer, -7, -2, 2, 0.15625f, 0.3125f, 1, 0, 0, light);
        arrowVertex(pose, buffer, -7, -2, -2, 0.0f, 0.3125f, 1, 0, 0, light);
        for (int j = 0; j < 4; j++) {
            poseStack.mulPose(Axis.XP.rotationDegrees(90.0f));
            arrowVertex(pose, buffer, -8, -2, 0, 0.0f, 0.0f, 0, 1, 0, light);
            arrowVertex(pose, buffer, 8, -2, 0, 0.5f, 0.0f, 0, 1, 0, light);
            arrowVertex(pose, buffer, 8, 2, 0, 0.5f, 0.15625f, 0, 1, 0, light);
            arrowVertex(pose, buffer, -8, 2, 0, 0.0f, 0.15625f, 0, 1, 0, light);
        }
        poseStack.popPose();
    }

    private static void arrowVertex(PoseStack.Pose pose, VertexConsumer buffer, int x, int y, int z, float u, float v, int nx, int ny, int nz,
                                    int light) {
        buffer.addVertex(pose, x, y, z).setColor(-1).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
    }

    private static void stinger(CorpseRenderState state, PoseStack poseStack, MultiBufferSource buffers) {
        poseStack.pushPose();
        poseStack.mulPose(Axis.XP.rotationDegrees(45.0f));
        poseStack.scale(0.09375f, 0.09375f, 0.09375f);
        poseStack.translate(-4.0f, 0.0f, 0.0f);
        VertexConsumer buffer = buffers.getBuffer(RenderType.entityCutoutNoCull(STINGER));
        int light = state.lightCoords;
        for (int i = 0; i < 4; i++) {
            poseStack.mulPose(Axis.XP.rotationDegrees(90.0f));
            PoseStack.Pose pose = poseStack.last();
            stingerVertex(buffer, pose, -4.5f, -1, 0.0f, 0.0f, light);
            stingerVertex(buffer, pose, 4.5f, -1, 0.125f, 0.0f, light);
            stingerVertex(buffer, pose, 4.5f, 1, 0.125f, 0.0625f, light);
            stingerVertex(buffer, pose, -4.5f, 1, 0.0f, 0.0625f, light);
        }
        poseStack.popPose();
    }

    private static void stingerVertex(VertexConsumer buffer, PoseStack.Pose pose, float x, int y, float u, float v, int light) {
        buffer.addVertex(pose, x, y, 0.0f).setColor(-1).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, 1, 0);
    }

    /** The trident stays planted in the body, prongs in, shaft leaning back. */
    private void submitTrident(CorpseRenderState state, PoseStack poseStack, MultiBufferSource buffers) {
        poseStack.pushPose();
        poseStack.translate(0.0, state.bob, 0.0);
        poseStack.mulPose(Axis.YP.rotationDegrees(180.0f - state.bodyYaw));
        poseStack.translate(0.08, 0.3, 0.2);
        poseStack.mulPose(Axis.YP.rotationDegrees((state.seed & 63) * 5f));
        poseStack.mulPose(Axis.ZP.rotationDegrees(18f));
        trident.renderToBuffer(poseStack, buffers.getBuffer(trident.renderType(TRIDENT_TEXTURE)), state.lightCoords, OverlayTexture.NO_OVERLAY);
        poseStack.popPose();
    }

    private static void sheet(CorpseRenderState state, ResourceLocation texture, PoseStack poseStack, MultiBufferSource buffers, float x, float y,
                              float z, float half, float yaw) {
        int light = state.lightCoords;
        poseStack.pushPose();
        poseStack.translate(x, y, z);
        poseStack.mulPose(Axis.YP.rotationDegrees(yaw));
        VertexConsumer buffer = buffers.getBuffer(RenderType.entityTranslucent(texture));
        PoseStack.Pose pose = poseStack.last();
        vertex(buffer, pose, -half, 0, -half, 0, 0, light);
        vertex(buffer, pose, -half, 0, half, 0, 1, light);
        vertex(buffer, pose, half, 0, half, 1, 1, light);
        vertex(buffer, pose, half, 0, -half, 1, 0, light);
        poseStack.popPose();
    }

    private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, float x, float y, float z, float u, float v, int light) {
        buffer.addVertex(pose, x, y, z).setColor(-1).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, 1, 0);
    }

    /** Held items fell from the hands and lie flat beside them. */
    private void submitDroppedHeld(CorpseRenderState state, PoseStack poseStack, MultiBufferSource buffers) {
        poseStack.pushPose();
        poseStack.translate(0.0, state.bob, 0.0);
        poseStack.mulPose(Axis.YP.rotationDegrees(180.0f - state.bodyYaw));
        if (!state.rightHandItem.isEmpty()) {
            flat(state, state.rightHandItem, poseStack, buffers, -0.62f, 0.03f, 0.05f, 60f + (state.seed & 31), 0.75f);
        }
        if (!state.leftHandItem.isEmpty()) {
            flat(state, state.leftHandItem, poseStack, buffers, 0.62f, 0.03f, 0.1f, -50f - (state.seed & 31), 0.75f);
        }
        poseStack.popPose();
    }

    private void flat(CorpseRenderState state, ItemStack item, PoseStack poseStack, MultiBufferSource buffers, float x, float y, float z, float yaw,
                      float scale) {
        poseStack.pushPose();
        poseStack.translate(x, y, z);
        poseStack.mulPose(Axis.YP.rotationDegrees(yaw));
        // Face up, so the lit front of the item sprite is the side you see.
        poseStack.mulPose(Axis.XP.rotationDegrees(-90f));
        poseStack.scale(scale, scale, scale);
        items.renderStatic(item, ItemDisplayContext.NONE, state.lightCoords, OverlayTexture.NO_OVERLAY, poseStack, buffers, state.level, (int) state.seed);
        poseStack.popPose();
    }

    /** A shallow burial shows one arm reaching out of the pile at the marker spot. */
    private void submitMarker(CorpseRenderState state, PlayerSkin skin, PoseStack poseStack, MultiBufferSource buffers) {
        ModelPart arm = state.slim ? slimMarkerArm : wideMarkerArm;
        arm.resetPose();
        arm.x = 0;
        arm.y = 0;
        arm.z = 0;
        float tilt = (((state.seed >>> 20) & 31) - 15) * 1.2f;
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(180.0f - state.bodyYaw));
        // Unflipped model space puts the hand at the top; the shoulder sits under the surface.
        poseStack.translate(0.0, -0.3, 0.0);
        poseStack.mulPose(Axis.ZP.rotationDegrees(tilt));
        poseStack.mulPose(Axis.XP.rotationDegrees(-tilt * 0.6f));
        arm.render(poseStack, buffers.getBuffer(RenderType.entityTranslucent(skin.texture())), state.lightCoords, OverlayTexture.NO_OVERLAY);
        poseStack.popPose();
    }
}
