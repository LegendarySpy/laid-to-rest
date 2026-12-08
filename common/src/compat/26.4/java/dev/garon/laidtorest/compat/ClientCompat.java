package dev.garon.laidtorest.compat;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.component.ResolvableProfile;
import org.jspecify.annotations.Nullable;

public final class ClientCompat {
    private static final Map<Identifier, TextureResources> OWN_TEXTURES = new HashMap<>();
    private static final int MAX_DOWNLOADED = 256;
    private static final Map<Identifier, NativeImage> DOWNLOADED_PIXELS = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Identifier, NativeImage> eldest) {
            if (size() > MAX_DOWNLOADED) {
                eldest.getValue().close();
                return true;
            }
            return false;
        }
    };

    private ClientCompat() {
    }

    public static void rotate(PoseStack poseStack, Axis axis, float degrees) {
        poseStack.rotateDegrees(axis, degrees);
    }

    public static <S> void submitModel(OrderedSubmitNodeCollector collector, Model<? super S> model, S state, PoseStack poseStack,
                                       RenderType type, int light, int overlay, int outline) {
        collector.submitModel(model, state, poseStack, type, light, overlay, outline);
    }

    public static <S> void submitTintedModel(OrderedSubmitNodeCollector collector, Model<? super S> model, S state, PoseStack poseStack,
                                             RenderType type, int light, int overlay, int tint, int outline) {
        collector.submitModel(model, state, poseStack, type, light, overlay, tint, null, outline);
    }

    public static void submitPart(OrderedSubmitNodeCollector collector, ModelPart part, PoseStack poseStack, RenderType type,
                                  int light, int overlay, int outline) {
        collector.submitModelPart(part, poseStack, type, light, overlay, null, -1, outline);
    }

    public static RenderType armorType(Identifier texture, boolean glint) {
        return glint ? RenderTypes.armorCutoutNoCullGlint(texture) : RenderTypes.armorCutoutNoCull(texture);
    }

    /** The glint is part of {@link #armorType} here. */
    public static @Nullable RenderType armorGlintPass(boolean glint) {
        return null;
    }

    public static void drawFace(GuiGraphicsExtractor g, ResolvableProfile profile, int x, int y, int size) {
        PlayerFaceExtractor.extractRenderState(g, profile, x, y, size);
    }

    public static void setVisible(AbstractWidget widget, boolean visible) {
        widget.setVisible(visible);
    }

    /** Registers a texture made from {@code image}, which it takes ownership of. */
    public static void registerTexture(Identifier id, NativeImage image) {
        TextureResources resources;
        try (image) {
            resources = TextureResources.from2dImage(id::toString, image);
        }
        Minecraft.getInstance().getTextureManager().registerProvider(id, new ExternalTextureProvider(resources));
        TextureResources old = OWN_TEXTURES.put(id, resources);
        if (old != null) {
            old.close();
        }
    }

    public static void releaseTexture(Identifier id) {
        Minecraft.getInstance().getTextureManager().release(id);
        TextureResources resources = OWN_TEXTURES.remove(id);
        if (resources != null) {
            resources.close();
        }
    }

    /** A copy of the pixels of a texture that isn't loaded from resources, such as a downloaded skin, or null. */
    public static @Nullable NativeImage copyPixels(Identifier id) {
        synchronized (DOWNLOADED_PIXELS) {
            NativeImage pixels = DOWNLOADED_PIXELS.get(id);
            return pixels != null ? copy(pixels) : null;
        }
    }

    /** Downloaded skins only live on the GPU since 26.4, so a copy is kept for death scenes to paint on. */
    public static void keepDownloadedPixels(Identifier id, NativeImage pixels) {
        NativeImage copy = copy(pixels);
        synchronized (DOWNLOADED_PIXELS) {
            NativeImage old = DOWNLOADED_PIXELS.put(id, copy);
            if (old != null) {
                old.close();
            }
        }
    }

    private static NativeImage copy(NativeImage pixels) {
        NativeImage copy = new NativeImage(pixels.getWidth(), pixels.getHeight(), false);
        copy.copyFrom(pixels);
        return copy;
    }
}
