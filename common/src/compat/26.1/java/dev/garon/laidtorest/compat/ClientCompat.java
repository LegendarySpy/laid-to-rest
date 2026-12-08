package dev.garon.laidtorest.compat;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.DynamicTexture;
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

    public static void setVisible(AbstractWidget widget, boolean visible) {
        widget.visible = visible;
    }

    /** Registers a texture made from {@code image}, which it takes ownership of. */
    public static void registerTexture(Identifier id, NativeImage image) {
        Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(id::toString, image));
    }

    public static void releaseTexture(Identifier id) {
        Minecraft.getInstance().getTextureManager().release(id);
    }

    /** A copy of the pixels of a texture that isn't loaded from resources, such as a downloaded skin, or null. */
    public static @Nullable NativeImage copyPixels(Identifier id) {
        if (Minecraft.getInstance().getTextureManager().getTexture(id) instanceof DynamicTexture dynamic && dynamic.getPixels() != null) {
            NativeImage pixels = dynamic.getPixels();
            NativeImage copy = new NativeImage(pixels.getWidth(), pixels.getHeight(), false);
            copy.copyFrom(pixels);
            return copy;
        }
        return null;
    }
}
