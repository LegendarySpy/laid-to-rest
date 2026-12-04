package dev.garon.laidtorest.client.scene;

import com.mojang.blaze3d.platform.NativeImage;
import dev.garon.laidtorest.LaidToRest;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Small procedural ground decals drawn by the corpse itself; never placed in the world. */
public final class SceneDecals {
    public enum Kind { ASH, DUST, SCORCH, DAMP, WEB, SCULK, CRATER }

    private static final int SIZE = 32;
    private static final int VARIANTS = 4;
    private static final Map<Kind, ResourceLocation[]> TEXTURES = new EnumMap<>(Kind.class);

    private SceneDecals() {
    }

    public static ResourceLocation texture(Kind kind, long seed) {
        ResourceLocation[] set = TEXTURES.computeIfAbsent(kind, k -> new ResourceLocation[VARIANTS]);
        int v = Math.floorMod(seed, VARIANTS);
        if (set[v] == null) {
            ResourceLocation id = LaidToRest.id("decal/" + kind.name().toLowerCase(java.util.Locale.ROOT) + "_" + v);
            Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(build(kind, seed * 31 + v)));
            set[v] = id;
        }
        return set[v];
    }

    private static NativeImage build(Kind kind, long seed) {
        NativeImage img = new NativeImage(SIZE, SIZE, true);
        float c = (SIZE - 1) / 2f;
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                float dx = (x - c) / c;
                float dy = (y - c) / c;
                float r = Mth.sqrt(dx * dx + dy * dy);
                float n = ScenePainter.hash(x, y, seed);
                float ang = (float) Math.atan2(dy, dx);
                int argb = switch (kind) {
                    case ASH -> ring(r, n, 0.95f, 0x2A2522, 0x6B6560, 0.85f);
                    case SCORCH -> {
                        float rays = ScenePainter.hash((int) ((ang + Math.PI) * 5), 0, seed);
                        yield r < 0.55f + rays * 0.45f && n > r * 0.7f ? argb(r < 0.3f ? 0x0E0C0B : 0x2B2622, 0.85f - r * 0.5f) : 0;
                    }
                    case DUST -> {
                        // Impact cracks radiating out, with a few scuffs near the middle.
                        boolean crack = Math.abs(Mth.sin(ang * 3 + (seed & 7))) < 0.07f && r > 0.2f && r < 0.9f && n > 0.15f;
                        yield crack ? argb(0x3A3024, 0.75f) : r < 0.45f && n < 0.12f ? argb(0x4E4334, 0.5f) : 0;
                    }
                    case DAMP -> r < 0.8f + n * 0.15f ? argb(0x0E1A22, 0.38f * (1f - r * 0.6f)) : 0;
                    case SCULK -> r < 0.85f && n > r * 0.9f ? argb(n > 0.93f ? 0x29DFEB : 0x0B3A40, n > 0.93f ? 0.95f : 0.75f) : 0;
                    case CRATER -> {
                        // Dark pressed center, a lit rim, cracks running out.
                        boolean crack = Math.abs(Mth.sin(ang * 4 + (seed & 7))) < 0.06f && r > 0.35f && r < 0.95f;
                        yield r < 0.45f ? argb(0x1E1912, 0.75f) : r < 0.55f ? argb(0x9A8A6A, 0.7f) : crack ? argb(0x2A2218, 0.9f) : 0;
                    }
                    case WEB -> {
                        // Spokes plus a few loose rings; the rest is transparent.
                        float spokes = Math.abs(Mth.sin(ang * 6 + (seed & 3)));
                        float ring = Math.abs((r * 6.5f + n * 0.15f) % 1f - 0.5f);
                        boolean thread = r < 0.95f && (spokes < 0.06f || (ring < 0.06f && r > 0.15f));
                        yield thread && n > 0.12f ? argb(0xEEEEEE, 0.85f) : 0;
                    }
                };
                Pixels.set(img, x, y, argb);
            }
        }
        return img;
    }

    private static int ring(float r, float n, float edge, int dark, int light, float alpha) {
        if (r > edge || n < r * r * 0.9f) {
            return 0;
        }
        return argb(n > 0.7f ? light : dark, alpha * (1f - r * 0.5f));
    }

    private static int argb(int rgb, float alpha) {
        return ((int) (Mth.clamp(alpha, 0f, 1f) * 255) << 24) | rgb;
    }
}
