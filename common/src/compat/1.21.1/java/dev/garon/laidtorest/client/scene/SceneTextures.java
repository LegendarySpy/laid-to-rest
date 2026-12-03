package dev.garon.laidtorest.client.scene;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import dev.garon.laidtorest.LaidToRest;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import org.jspecify.annotations.Nullable;
import org.lwjgl.opengl.GL11;

/** Treated copies of skin and armor textures, keyed by source, recipe and stage; sources are never modified. */
public final class SceneTextures {
    /** Soft cap; each entry is a 64x64 or 64x32 texture. Entries in recent use are never evicted. */
    private static final int MAX_ENTRIES = 256;
    private static final long IDLE_BEFORE_EVICT_MS = 5_000;

    private record Key(ResourceLocation source, int sourceIdentity, boolean slim, boolean armor, ScenePainter.Params params) {
    }

    private static final class Entry {
        final ResourceLocation id;
        long lastUsed;

        Entry(ResourceLocation id) {
            this.id = id;
        }
    }

    private static final Map<Key, Entry> CACHE = new LinkedHashMap<>(16, 0.75f, true);
    private static final Set<ResourceLocation> FAILED = new HashSet<>();
    private static int nextId;

    private SceneTextures() {
    }

    /** Returns a treated copy of {@code source}, or null to fall back to the untouched texture. */
    public static @Nullable ResourceLocation treated(ResourceLocation source, boolean slim, boolean armor, ScenePainter.Params params) {
        if (FAILED.contains(source)) {
            return null;
        }
        TextureManager textures = Minecraft.getInstance().getTextureManager();
        AbstractTexture current = textures.getTexture(source);
        Key key = new Key(source, System.identityHashCode(current), slim, armor, params);
        long now = System.currentTimeMillis();
        Entry cached = CACHE.get(key);
        if (cached != null) {
            cached.lastUsed = now;
            return cached.id;
        }
        NativeImage src = readPixels(current, source);
        if (src == null) {
            FAILED.add(source);
            LaidToRest.LOG.info("Death scene: can't read {}, drawing it untreated", source);
            return null;
        }
        try (src) {
            NativeImage out = paint(src, slim, armor, params);
            if (out == null) {
                FAILED.add(source);
                return null;
            }
            ResourceLocation id = LaidToRest.id("scene/" + nextId++);
            textures.register(id, new DynamicTexture(out));
            Entry entry = new Entry(id);
            entry.lastUsed = now;
            CACHE.put(key, entry);
            evict(textures, now);
            return id;
        }
    }

    private static @Nullable NativeImage paint(NativeImage src, boolean slim, boolean armor, ScenePainter.Params params) {
        int w = src.getWidth();
        int h = src.getHeight();
        // Only the standard sheets have a known layout; high-resolution packs are scaled onto it.
        boolean known = armor ? w * 32 == h * 64 : w == h;
        if (!known || w < 64 || w % 64 != 0) {
            return null;
        }
        int scale = w / 64;
        SkinLayout layout = armor ? SkinLayout.armor() : SkinLayout.skin(slim);
        int sh = armor ? 32 : 64;
        ScenePainter painter = new ScenePainter(params, layout, 64, sh,
            (sx, sy) -> sx < 0 || sy < 0 || sx >= 64 || sy >= sh ? 0 : Pixels.get(src, sx * scale, sy * scale));
        NativeImage out = new NativeImage(w, h, false);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int argb = Pixels.get(src, x, y);
                SkinLayout.Texel t = layout.locate(x / scale, y / scale);
                Pixels.set(out, x, y, t == null ? argb : painter.paint(argb, t, x / scale, y / scale));
            }
        }
        return out;
    }

    private static @Nullable NativeImage readPixels(AbstractTexture texture, ResourceLocation source) {
        if (texture instanceof DynamicTexture dynamic && dynamic.getPixels() != null) {
            NativeImage pixels = dynamic.getPixels();
            NativeImage copy = new NativeImage(pixels.getWidth(), pixels.getHeight(), false);
            copy.copyFrom(pixels);
            return copy;
        }
        Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(source);
        if (resource.isEmpty()) {
            return downloadFromGpu(texture);
        }
        try (InputStream in = resource.get().open()) {
            return NativeImage.read(in);
        } catch (IOException e) {
            return null;
        }
    }

    /** Downloaded skins keep no pixels on the CPU, so read them back from the bound texture. */
    private static @Nullable NativeImage downloadFromGpu(AbstractTexture texture) {
        if (texture.getId() <= 0) {
            return null;
        }
        GlStateManager._bindTexture(texture.getId());
        int w = GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
        int h = GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
        if (w <= 0 || h <= 0) {
            return null;
        }
        NativeImage image = new NativeImage(w, h, false);
        image.downloadTexture(0, false);
        return image;
    }

    /** Releases least-recently-used textures over the cap, but only ones no body has drawn for a while. */
    private static void evict(TextureManager textures, long now) {
        Iterator<Map.Entry<Key, Entry>> it = CACHE.entrySet().iterator();
        while (CACHE.size() > MAX_ENTRIES && it.hasNext()) {
            Entry e = it.next().getValue();
            if (now - e.lastUsed < IDLE_BEFORE_EVICT_MS) {
                break;
            }
            textures.release(e.id);
            it.remove();
        }
    }
}
