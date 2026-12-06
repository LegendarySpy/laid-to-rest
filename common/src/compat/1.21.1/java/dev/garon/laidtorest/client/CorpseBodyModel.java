package dev.garon.laidtorest.client;

import dev.garon.laidtorest.corpse.BodyPose;
import dev.garon.laidtorest.corpse.SceneCause;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;

/** Humanoid parts posed from authored angles; the same pose drives the armor models. */
public class CorpseBodyModel extends HumanoidModel<LivingEntity> {
    /** Pixels the head is shifted off the ground; the head is 2px deeper than the torso on each side. */
    public static final float HEAD_LIFT = 2.0f;

    private final @Nullable ModelPart rightPants;
    private final @Nullable ModelPart leftPants;
    // Skin overlay layers are separate parts here; each follows the limb it covers.
    private final List<ModelPart[]> overlays = new ArrayList<>();

    public CorpseBodyModel(ModelPart root) {
        super(root, RenderType::entityTranslucent);
        // Models start as babies in 1.21.1; vanilla renderers reset this per entity, ours never does.
        this.young = false;
        this.rightPants = root.hasChild("right_pants") ? root.getChild("right_pants") : null;
        this.leftPants = root.hasChild("left_pants") ? root.getChild("left_pants") : null;
        addOverlay(root, "jacket", body);
        addOverlay(root, "left_sleeve", leftArm);
        addOverlay(root, "right_sleeve", rightArm);
        addOverlay(root, "left_pants", leftLeg);
        addOverlay(root, "right_pants", rightLeg);
    }

    private void addOverlay(ModelPart root, String name, ModelPart parent) {
        if (root.hasChild(name)) {
            overlays.add(new ModelPart[] {root.getChild(name), parent});
        }
    }

    @Override
    protected Iterable<ModelPart> bodyParts() {
        List<ModelPart> parts = new ArrayList<>();
        super.bodyParts().forEach(parts::add);
        for (ModelPart[] overlay : overlays) {
            parts.add(overlay[0]);
        }
        return parts;
    }

    public void pose(CorpseRenderState state) {
        for (ModelPart part : new ModelPart[] {head, hat, body, rightArm, leftArm, rightLeg, leftLeg}) {
            part.resetPose();
        }
        for (ModelPart[] overlay : overlays) {
            overlay[0].resetPose();
        }
        // Small deterministic variation so neighbouring bodies don't look stamped.
        float v = ((state.seed >>> 16) & 255) / 255f - 0.5f;
        boolean variant = ((state.seed >>> 24) & 1) == 0;
        // The head rests on the ground instead of sinking into it; the shift flips for face-down bodies.
        head.z += state.faceDown ? HEAD_LIFT : -HEAD_LIFT;
        switch (state.pose) {
            case BACK -> {
                head.yRot = 0.6f * v;
                head.xRot = -0.1f;
                if (variant) {
                    rightArm.zRot = 0.5f + 0.2f * v;
                    leftArm.zRot = -1.1f + 0.2f * v;
                    leftArm.xRot = -0.2f;
                    rightLeg.zRot = 0.1f;
                    leftLeg.zRot = -0.22f;
                } else {
                    rightArm.zRot = 0.25f;
                    rightArm.xRot = -0.35f + 0.2f * v;
                    leftArm.zRot = -0.45f;
                    rightLeg.zRot = 0.2f + 0.1f * v;
                    leftLeg.zRot = -0.08f;
                    leftLeg.xRot = -0.15f;
                }
            }
            case IMPACT -> {
                head.yRot = 1.1f * (v < 0 ? -1 : 1);
                rightArm.zRot = 1.3f;
                rightArm.xRot = 0.2f;
                leftArm.zRot = -0.25f;
                rightLeg.zRot = 0.3f;
                leftLeg.zRot = -0.1f;
                leftLeg.xRot = 0.25f;
            }
            case FLOAT -> {
                head.xRot = -0.3f;
                rightArm.zRot = 1.0f + 0.15f * v;
                leftArm.zRot = -1.0f + 0.15f * v;
                rightLeg.zRot = 0.22f;
                leftLeg.zRot = -0.22f;
            }
            case CURLED -> {
                // Huddled against the cold: arms pressed to the sides, chin tucked, knees drawn up and together.
                head.xRot = -0.3f;
                rightArm.xRot = -0.15f;
                leftArm.xRot = -0.12f;
                rightArm.zRot = 0.04f;
                leftArm.zRot = -0.04f;
                rightLeg.xRot = -0.5f;
                leftLeg.xRot = -0.38f;
                rightLeg.zRot = -0.05f;
                leftLeg.zRot = 0.05f;
            }
            case COMPACT -> {
                head.xRot = 0.3f;
                rightArm.zRot = 0.1f;
                leftArm.zRot = -0.1f;
                rightLeg.xRot = -0.6f;
                leftLeg.xRot = -0.4f;
            }
        }
        jitter(state.seed, state.faceDown);
        reshape(state);
        hat.copyFrom(head);
        for (ModelPart[] overlay : overlays) {
            overlay[0].copyFrom(overlay[1]);
        }
        // Pull the pants layer in a hair so it never shares a plane with the jacket at the waist.
        for (ModelPart pants : new ModelPart[] {rightPants, leftPants}) {
            if (pants != null) {
                pants.xScale = 0.97f;
                pants.zScale = 0.97f;
            }
        }
    }

    /** Shape changes that belong to the death itself, applied to body and armor alike. */
    private void reshape(CorpseRenderState state) {
        switch (state.cause) {
            case STARVED -> {
                // Wasted: narrower limbs and torso.
                for (ModelPart limb : new ModelPart[] {rightArm, leftArm}) {
                    limb.xScale = 0.8f;
                    limb.zScale = 0.8f;
                }
                for (ModelPart limb : new ModelPart[] {rightLeg, leftLeg}) {
                    limb.xScale = 0.85f;
                    limb.zScale = 0.85f;
                }
                body.xScale = 0.88f;
                body.zScale = 0.82f;
                head.xScale = 0.96f;
                head.zScale = 0.96f;
            }
            case STING -> {
                // Swollen from the stings.
                head.xScale = 1.06f;
                head.yScale = 1.04f;
                head.zScale = 1.06f;
            }
            case MELEE -> head.yRot += (state.seed & 1) == 0 ? 0.7f : -0.7f;
            case CRUSHED, MACE -> {
                // Pressed flat from above: lying down, depth is the model's Z axis.
                float flat = state.cause == SceneCause.CRUSHED ? 0.55f : 0.8f;
                for (ModelPart part : new ModelPart[] {head, body, rightArm, leftArm, rightLeg, leftLeg}) {
                    part.zScale = flat;
                    part.xScale = 1f + (1f - flat) * 0.35f;
                }
            }
            case SONIC -> {
                // Thrown back hard, arms flung wide.
                rightArm.zRot += 0.5f;
                leftArm.zRot -= 0.5f;
                head.xRot -= 0.2f;
            }
            default -> {
            }
        }
    }

    /** Every body gets its own small offsets so no two lie exactly alike; stable per corpse. */
    private void jitter(long seed, boolean faceDown) {
        ModelPart[] parts = {head, rightArm, leftArm, rightLeg, leftLeg};
        // Limbs only lift away from the ground: forward for face-up bodies, backward for face-down ones.
        float skyward = faceDown ? 1f : -1f;
        for (int i = 0; i < parts.length; i++) {
            float limit = i == 0 ? 0.35f : 0.22f;
            parts[i].xRot += i == 0 ? (wobble(seed, 0) - 0.5f) * limit : skyward * wobble(seed, i * 3) * limit * 1.5f;
            parts[i].yRot += (wobble(seed, i * 3 + 1) - 0.5f) * limit;
            parts[i].zRot += (wobble(seed, i * 3 + 2) - 0.5f) * 2f * limit;
        }
    }

    private static float wobble(long seed, int salt) {
        long h = seed * 0x9E3779B97F4A7C15L + salt * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 29;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 32;
        return (h >>> 40) / (float) (1L << 24);
    }
}
