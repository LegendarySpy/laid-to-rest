package dev.garon.laidtorest.compat;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.component.ResolvableProfile;
import org.jspecify.annotations.Nullable;

public final class ClientCompat {
    private ClientCompat() {
    }

    public static void rotate(PoseStack poseStack, Axis axis, float degrees) {
        poseStack.mulPose(axis.rotationDegrees(degrees));
    }

    public static <S> void submitModel(OrderedSubmitNodeCollector collector, Model<? super S> model, S state, PoseStack poseStack,
                                       RenderType type, int light, int overlay, int outline) {
        collector.submitModel(model, state, poseStack, type, light, overlay, outline, null);
    }

    public static <S> void submitTintedModel(OrderedSubmitNodeCollector collector, Model<? super S> model, S state, PoseStack poseStack,
                                             RenderType type, int light, int overlay, int tint, int outline) {
        collector.submitModel(model, state, poseStack, type, light, overlay, tint, null, outline, null);
    }

    public static void submitPart(OrderedSubmitNodeCollector collector, ModelPart part, PoseStack poseStack, RenderType type,
                                  int light, int overlay, int outline) {
        collector.submitModelPart(part, poseStack, type, light, overlay, null, false, false, -1, null, outline);
    }

    public static RenderType armorType(Identifier texture, boolean glint) {
        return RenderTypes.armorCutoutNoCull(texture);
    }

    public static @Nullable RenderType armorGlintPass(boolean glint) {
        return glint ? RenderTypes.armorEntityGlint() : null;
    }

    public static void drawFace(GuiGraphicsExtractor g, ResolvableProfile profile, int x, int y, int size) {
        PlayerFaceExtractor.extractRenderState(g, Minecraft.getInstance().playerSkinRenderCache().getOrDefault(profile).playerSkin(), x, y, size);
    }
}
