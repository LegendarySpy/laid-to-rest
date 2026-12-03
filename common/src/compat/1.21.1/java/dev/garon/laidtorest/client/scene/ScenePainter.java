package dev.garon.laidtorest.client.scene;

import dev.garon.laidtorest.client.scene.SkinLayout.Face;
import dev.garon.laidtorest.client.scene.SkinLayout.Texel;
import dev.garon.laidtorest.corpse.SceneCause;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;

/** Per-texel death-scene treatment that keeps the original pixel grid and shading. */
public final class ScenePainter {
    private static final int[] CHAR = {0x0D0907, 0x1C120D, 0x2E1B12, 0x452A1B, 0x5E3D29};
    private static final int[] SCORCH = {0x3A1E10, 0x6A3518, 0x8F4E22, 0xB0703A};
    private static final int[] EMBER = {0x7A1C05, 0xC23F0A, 0xF07A18, 0xFFC25A};
    private static final int[] FROST = {0x5D8FB3, 0x8CC3E0, 0xC4E9F7, 0xF2FCFF};
    private static final int[] DUST = {0x8A7B62, 0xA8987B, 0xC7B896, 0xE2D6B8};
    private static final int[] SOOT = {0x141414, 0x232120, 0x3A3532, 0x55504A};
    private static final int[] BURN = {0x2A140A, 0x5C2A10, 0xA85A20, 0xE0A050};
    private static final int WET_TINT = 0x1F4A55;
    private static final int WET_MUL = 0x7FA8B0;
    private static final int WET_SHEEN = 0xBFEFF0;
    private static final int SHADOW_TINT = 0x3B3350;
    private static final int WEB = 0xDADADA;
    private static final int SICK = 0x7E9A5C;
    private static final int[] VEIN = {0x2A1636, 0x3E2450, 0x4F6A28};
    private static final int BRUISE = 0x5B3A6B;
    private static final int DIRT = 0x5A4A36;
    private static final int WELT = 0xD98A8A;
    private static final int SPINE = 0x2F4A1E;
    private static final int SPINE_TIP = 0xC8D49A;
    private static final int SCRATCH = 0xB25A5A;
    private static final int SWELL_LIGHT = 0xF0B0A8;
    private static final int SWELL_DARK = 0x8E4E4E;
    private static final int HOLLOW = 0x4A3F55;
    private static final int[] SCULK = {0x052A30, 0x0B4650, 0x0F6A70, 0x29DFEB};
    private static final int[] ASH = {0x1A1A1A, 0x2C2A29, 0x45413E, 0x6B6661};

    /** Reads the source texture in 64-wide layout coordinates; 0 outside it. */
    public interface Source {
        int argb(int x, int y);
    }

    /** A point feature (bruise, welt, sting) on one face of one part, so it never bleeds across a texture seam. */
    private record Spot(int x, int y, SkinLayout.Part part, Face face, float radius) {
    }

    /** Everything a recipe needs, already reduced to cache-friendly stages. */
    public record Params(SceneCause cause, Face groundFace, float blastAlong, float blastAcross, long seed, float cooled, float wetness,
                         float frost, boolean armor) {
    }

    private final Params p;
    private final Set<Long> lightning;
    private final Set<Long> lines = new HashSet<>();
    private final List<Spot> spots = new ArrayList<>();
    private final Map<Long, Integer> eyelids = new HashMap<>();

    public ScenePainter(Params params, SkinLayout layout, int width, int height, Source source) {
        this.p = params;
        this.lightning = switch (params.cause()) {
            case LIGHTNING -> lightningPaths(layout, width, height, params.seed());
            case POISON -> lightningPaths(layout, width, height, params.seed() ^ 0x9015L);
            default -> new HashSet<>();
        };
        Random r = new Random(params.seed() ^ (params.armor() ? 0xA5L : 0x5AL));
        switch (params.cause()) {
            case MELEE -> {
                strokes(layout, r, width, height, 7, 4, 7, true);
                spots(layout, r, width, height, 5, 2.6f, true);
            }
            case PRICKED -> {
                strokes(layout, r, width, height, 7, 4, 7, false);
                spots(layout, r, width, height, 20, 1.6f, false);
            }
            case STING -> spots(layout, r, width, height, 5, 3.0f, false);
            case IMPALED, TRIDENT -> spots(layout, r, width, height, 2, 2.2f, false);
            default -> {
            }
        }
        if (!params.armor()) {
            closeEyes(source);
        }
        if (params.cause() == SceneCause.WITHERED) {
            lightning.addAll(lightningPaths(layout, width, height, params.seed() ^ 0x3171L));
        }
    }

    private static long key(int x, int y) {
        return ((long) x << 32) | (y & 0xFFFFFFFFL);
    }

    public int paint(int argb, Texel t, int x, int y) {
        int alpha = FastColor.ARGB32.alpha(argb);
        if (alpha == 0) {
            return argb;
        }
        int rgb = argb & 0xFFFFFF;
        float noise = hash(x, y, p.seed);
        Integer lid = t.part() == SkinLayout.Part.HEAD && !t.overlay() ? eyelids.get(key(x, y)) : null;
        if (lid != null) {
            rgb = lid;
        }
        if (p.cause == SceneCause.MELEE && (p.armor || t.overlay()) && lines.contains(key(x, y))) {
            // Slashed through: armor and the outer skin layer get a real hole.
            return 0;
        }
        rgb = painted(rgb);
        rgb = switch (p.cause) {
            case LAVA -> fire(rgb, t, x, y, noise, 1.0f);
            case FIRE -> fire(rgb, t, x, y, noise, 0.85f);
            case DROWNING -> rgb;
            case FALL -> dust(rgb, t, noise, 0.3f);
            case EXPLOSION -> explosion(rgb, t, noise);
            case LIGHTNING -> lightning(rgb, x, y);
            case FREEZING -> rgb;
            case COBWEB -> web(rgb, t, noise);
            case SUFFOCATION -> dust(rgb, t, noise, 0.35f);
            case POISON -> poison(rgb, x, y, noise);
            case MELEE -> melee(rgb, t, x, y, noise);
            case PRICKED -> pricked(rgb, t, x, y);
            case STING -> sting(rgb, t, x, y);
            case STARVED -> starved(rgb, t, x, y);
            case SONIC -> sonic(rgb, t, noise);
            case WITHERED -> withered(rgb, x, y, noise);
            case CRUSHED -> dust(rgb, t, noise, 0.5f);
            case IMPALED, TRIDENT -> impaled(rgb, t, x, y);
            case MACE -> mace(rgb, t, x, y);
            default -> rgb;
        };
        if (p.frost > 0 || p.cause == SceneCause.FREEZING) {
            rgb = frost(rgb, t, noise, p.cause == SceneCause.FREEZING ? Math.max(p.frost, 0.35f) : p.frost);
        }
        if (p.wetness > 0) {
            rgb = wet(rgb, t, noise, p.wetness);
        }
        return (alpha << 24) | rgb;
    }

    // ---- shared stylization: hue-shifted shadows and a slight pallor ----

    private static int painted(int rgb) {
        float l = luma(rgb);
        int out = desaturate(rgb, 0.18f);
        if (l < 0.45f) {
            out = mix(out, SHADOW_TINT, (0.45f - l) * 0.45f);
        }
        return out;
    }

    // ---- recipes ----

    private float groundness(Texel t) {
        Face ground = p.groundFace;
        Face sky = ground == Face.BACK ? Face.FRONT : Face.BACK;
        if (t.face() == ground) {
            return 1f;
        }
        if (t.face() == sky) {
            return 0.08f;
        }
        if (t.face() == Face.LEFT || t.face() == Face.RIGHT) {
            // Side faces: char creeps up from the edge that touched the ground.
            boolean groundAtLowFx = (t.face() == Face.RIGHT) == (ground == Face.BACK);
            float d = groundAtLowFx ? t.fx() : 1f - t.fx();
            return Mth.clamp(1f - d * 1.1f, 0f, 1f);
        }
        return 0.5f;
    }

    private int fire(int rgb, Texel t, int x, int y, float noise, float strength) {
        float g = groundness(t) * strength;
        float patch = hash(x >> 1, y >> 1, p.seed ^ 0x5EEDL);
        float k = Mth.clamp(g * 1.15f + (patch - 0.5f) * 0.6f, 0f, 1f);
        // Burn patches on the exposed faces too, so the body reads as burnt from above, not just underneath.
        float coarse = hash(x >> 2, y >> 2, p.seed ^ 0xC0A1L);
        k = Math.max(k, (patch * 0.6f + coarse * 0.6f - 0.35f) * 1.4f * strength);
        if (strength < 1f) {
            // Open fire burns from the feet up rather than from a contact side.
            k = Math.max(k, Mth.clamp((t.along() - 0.35f) * 1.6f * strength + (patch - 0.5f) * 0.5f, 0f, 1f));
        }
        int out = rgb;
        if (k > 0.72f) {
            out = ramp(CHAR, luma(rgb));
            float emberChance = (1f - p.cooled) * 0.12f;
            if (noise < emberChance) {
                out = ramp(EMBER, 1f - noise / Math.max(emberChance, 1e-3f) * 0.6f - p.cooled * 0.4f);
            }
        } else if (k > 0.42f) {
            out = mix(rgb, ramp(SCORCH, luma(rgb)), 0.75f);
        } else if (k > 0.25f && noise < 0.35f) {
            out = mix(rgb, ramp(SCORCH, luma(rgb)), 0.4f);
        }
        if (p.armor && k > 0.5f && (t.fy() < 0.12f || t.fy() > 0.88f || t.fx() < 0.12f || t.fx() > 0.88f)) {
            out = ramp(CHAR, luma(rgb) * 0.7f);
        }
        return out;
    }

    private int dust(int rgb, Texel t, float noise, float strength) {
        Face sky = p.groundFace == Face.BACK ? Face.FRONT : Face.BACK;
        float k = switch (t.face()) {
            case UP -> 0.55f;
            default -> t.face() == sky ? 0.9f : t.face() == p.groundFace ? 0.15f : 0.4f;
        } * strength;
        if (noise < k) {
            return mix(rgb, ramp(DUST, luma(rgb)), 0.45f);
        }
        return rgb;
    }

    private int explosion(int rgb, Texel t, float noise) {
        float facing = switch (t.face()) {
            case UP -> Math.max(0f, p.blastAlong);
            case DOWN -> Math.max(0f, -p.blastAlong);
            case RIGHT -> Math.max(0f, -p.blastAcross);
            case LEFT -> Math.max(0f, p.blastAcross);
            default -> 0.35f;
        };
        // Toward the blast along the body, soot thickens.
        float toward = p.blastAlong >= 0 ? 1f - t.along() : t.along();
        float lateral = p.blastAcross * t.across() * 0.5f;
        float k = Mth.clamp(facing * 0.8f + toward * 0.5f * Math.abs(p.blastAlong) + lateral + 0.1f, 0f, 1f);
        float rays = hash((int) (t.across() * 9 + 20), (int) (t.along() * 3), p.seed);
        if (noise + rays * 0.3f < k) {
            return ramp(SOOT, luma(rgb) * 0.9f);
        }
        if (noise < k + 0.2f) {
            return mix(rgb, ramp(SCORCH, luma(rgb)), 0.45f);
        }
        return rgb;
    }

    private int lightning(int rgb, int x, int y) {
        long key = ((long) x << 32) | (y & 0xFFFFFFFFL);
        if (lightning.contains(key)) {
            return ramp(BURN, 0.1f + hash(x, y, p.seed) * 0.35f);
        }
        for (int[] d : NEIGHBORS) {
            if (lightning.contains(((long) (x + d[0]) << 32) | ((y + d[1]) & 0xFFFFFFFFL))) {
                return mix(rgb, BURN[3], 0.55f);
            }
        }
        return rgb;
    }

    /** Sickly green pallor with dark veins branching under the skin. */
    private int poison(int rgb, int x, int y, float noise) {
        if (p.armor) {
            // Veins belong to the skin; armor only takes a faint sickly cast.
            return mix(rgb, SICK, 0.12f);
        }
        int out = mix(desaturate(rgb, 0.35f), SICK, 0.28f);
        long key = ((long) x << 32) | (y & 0xFFFFFFFFL);
        if (lightning.contains(key)) {
            return ramp(VEIN, noise);
        }
        return noise < 0.04f ? mix(out, VEIN[2], 0.6f) : out;
    }

    /** Bruises shaded as bumps on the side that took the blows, frayed rims around armor cuts, dirt scuffs. */
    private int melee(int rgb, Texel t, int x, int y, float noise) {
        if ((p.armor || t.overlay()) && nextToLine(x, y)) {
            return mix(rgb, 0x1A1410, 0.5f);
        }
        if (!p.armor && !t.overlay()) {
            float b = spotWeight(t, x, y);
            if (b > 0) {
                int out = mix(rgb, BRUISE, 0.35f + b * 0.5f);
                return shade(out, t, x, y);
            }
        }
        return facing(t) > 0.3f && noise < 0.07f ? mix(rgb, DIRT, 0.45f) : rgb;
    }

    /** Spines in raised welts, and scratches carved in with a highlight above and a shadow below. */
    private int pricked(int rgb, Texel t, int x, int y) {
        Spot center = spotAt(t, x, y);
        if (center != null) {
            return SPINE;
        }
        if (spotAt(t, x - 1, y + 1) != null) {
            return SPINE_TIP;
        }
        if (p.armor) {
            return rgb;
        }
        if (lines.contains(key(x, y))) {
            return mix(rgb, SCRATCH, 0.85f);
        }
        if (lines.contains(key(x, y + 1))) {
            return mix(rgb, 0xFFFFFF, 0.18f);
        }
        if (lines.contains(key(x, y - 1))) {
            return mix(rgb, 0x000000, 0.22f);
        }
        float w = spotWeight(t, x, y);
        return w > 0 ? mix(rgb, WELT, 0.2f + w * 0.6f) : rgb;
    }

    /** Swollen bumps: lit on the upper-left, shadowed lower-right, a dark puncture in the middle. */
    private int sting(int rgb, Texel t, int x, int y) {
        if (p.armor) {
            return rgb;
        }
        if (spotAt(t, x, y) != null) {
            return 0x3A2020;
        }
        float w = spotWeight(t, x, y);
        if (w <= 0) {
            return rgb;
        }
        int out = mix(rgb, WELT, 0.25f + w * 0.55f);
        return shade(out, t, x, y);
    }

    /** Hit by the Warden: deep sculk tint and ripple rings spreading from the chest, with a few glowing flecks. */
    private int sonic(int rgb, Texel t, float noise) {
        float dAlong = t.along() - 0.4f;
        float d = Mth.sqrt(dAlong * dAlong * 4f + t.across() * t.across());
        float ring = Mth.sin(d * 22f);
        int base = mix(rgb, ramp(SCULK, luma(rgb)), 0.55f);
        if (ring > 0.75f) {
            base = mix(base, SCULK[2], 0.45f);
        } else if (ring < -0.75f) {
            base = mix(base, SCULK[0], 0.4f);
        }
        return noise < 0.025f ? SCULK[3] : base;
    }

    /** Withered: ashen and blackened, flaking pale at the edges, with dark veins. */
    private int withered(int rgb, int x, int y, float noise) {
        if (lightning.contains(key(x, y))) {
            return 0x0B0909;
        }
        int out = ramp(ASH, luma(rgb) * 0.9f);
        out = mix(rgb, out, 0.8f);
        return noise < 0.06f ? mix(out, 0x9A948C, 0.6f) : out;
    }

    /** A puncture wound where the spike went in: dark center, swollen shaded rim. */
    private int impaled(int rgb, Texel t, int x, int y) {
        if (p.armor) {
            return spotAt(t, x, y) != null ? 0x1A1410 : rgb;
        }
        if (spotAt(t, x, y) != null) {
            return 0x2A1414;
        }
        float w = spotWeight(t, x, y);
        return w > 0 ? shade(mix(rgb, BRUISE, 0.3f + w * 0.4f), t, x, y) : rgb;
    }

    /** One heavy blow to the chest: a wide bruise and dented, darkened armor around it. */
    private int mace(int rgb, Texel t, int x, int y) {
        float dAlong = t.along() - 0.42f;
        float d = Mth.sqrt(dAlong * dAlong * 6f + t.across() * t.across());
        Face sky = p.groundFace == Face.BACK ? Face.FRONT : Face.BACK;
        if (t.part() != SkinLayout.Part.BODY || t.face() != sky || d > 0.7f) {
            return rgb;
        }
        float k = 1f - d / 0.7f;
        if (p.armor) {
            // Dent: dark inner hollow, a lit lower rim, darkened plate around it.
            if (d < 0.2f) {
                return mix(rgb, 0x151515, 0.55f);
            }
            if (d < 0.32f) {
                return mix(rgb, 0xFFFFFF, 0.35f);
            }
            return mix(rgb, 0x202020, 0.3f * k);
        }
        return mix(rgb, BRUISE, 0.35f + k * 0.5f);
    }

    /** Pale and hollow: sunken cheeks, dark circles, faint ribs on bare skin. The model is also narrowed. */
    private int starved(int rgb, Texel t, int x, int y) {
        int out = mix(desaturate(rgb, 0.45f), 0xD8D0C8, 0.12f);
        if (p.armor || t.overlay()) {
            return out;
        }
        if (t.part() == SkinLayout.Part.HEAD && t.face() == Face.FRONT) {
            int fx = x - 8;
            int fy = y - 8;
            if ((fx <= 1 || fx >= 6) && fy >= 4 && fy <= 6) {
                return mix(out, HOLLOW, 0.5f);
            }
            if (fy == 5 && (fx == 1 || fx == 2 || fx == 5 || fx == 6)) {
                return mix(out, 0x5A4466, 0.3f);
            }
        }
        if (t.part() == SkinLayout.Part.BODY && t.face() == Face.FRONT && y >= 21 && y <= 25 && (y & 1) == 1 && x != 23 && x != 24) {
            return mix(out, 0x3E3446, 0.22f);
        }
        return out;
    }

    /** Lighting for raised features: brighter toward the upper-left of a spot, darker toward the lower-right. */
    private int shade(int rgb, Texel t, int x, int y) {
        Spot s = nearest(t, x, y);
        if (s == null) {
            return rgb;
        }
        int dx = x - s.x;
        int dy = y - s.y;
        if (dx + dy < 0) {
            return mix(rgb, SWELL_LIGHT, 0.3f);
        }
        if (dx + dy > 1) {
            return mix(rgb, SWELL_DARK, 0.25f);
        }
        return rgb;
    }

    private float facing(Texel t) {
        return switch (t.face()) {
            case UP -> Math.max(0f, p.blastAlong);
            case DOWN -> Math.max(0f, -p.blastAlong);
            case RIGHT -> Math.max(0f, -p.blastAcross);
            case LEFT -> Math.max(0f, p.blastAcross);
            default -> t.face() == p.groundFace ? 0f : 0.5f;
        };
    }

    private boolean nextToLine(int x, int y) {
        for (int[] d : NEIGHBORS) {
            if (lines.contains(key(x + d[0], y + d[1]))) {
                return true;
            }
        }
        return false;
    }

    private Spot spotAt(Texel t, int x, int y) {
        for (Spot s : spots) {
            if (s.x == x && s.y == y && s.part == t.part() && s.face == t.face()) {
                return s;
            }
        }
        return null;
    }

    private Spot nearest(Texel t, int x, int y) {
        Spot best = null;
        float bestD = Float.MAX_VALUE;
        for (Spot s : spots) {
            if (s.part != t.part() || s.face != t.face()) {
                continue;
            }
            float d = (s.x - x) * (s.x - x) + (s.y - y) * (s.y - y);
            if (d < bestD && d <= s.radius * s.radius) {
                best = s;
                bestD = d;
            }
        }
        return best;
    }

    private float spotWeight(Texel t, int x, int y) {
        Spot s = nearest(t, x, y);
        if (s == null) {
            return 0f;
        }
        float d = Mth.sqrt((s.x - x) * (s.x - x) + (s.y - y) * (s.y - y));
        return Mth.clamp(1f - d / (s.radius + 0.5f), 0f, 1f);
    }

    // ---- feature placement ----

    /** Diagonal strokes that stay on one face of one part. Melee strokes prefer faces toward the attacker. */
    private void strokes(SkinLayout layout, Random r, int width, int height, int count, int minLen, int maxLen, boolean directional) {
        for (int n = 0, tries = 0; n < count && tries < 400; tries++) {
            int x = r.nextInt(width);
            int y = r.nextInt(height);
            Texel t = layout.locate(x, y);
            if (!usable(t, directional, r)) {
                continue;
            }
            int dy = r.nextBoolean() ? 1 : -1;
            int len = minLen + r.nextInt(maxLen - minLen + 1);
            for (int i = 0; i < len; i++) {
                Texel at = layout.locate(x + i, y + i * dy);
                if (at == null || at.part() != t.part() || at.face() != t.face()) {
                    break;
                }
                lines.add(key(x + i, y + i * dy));
            }
            n++;
        }
    }

    private void spots(SkinLayout layout, Random r, int width, int height, int count, float radius, boolean directional) {
        for (int n = 0, tries = 0; n < count && tries < 400; tries++) {
            int x = r.nextInt(width);
            int y = r.nextInt(height);
            Texel t = layout.locate(x, y);
            if (!usable(t, directional, r) || (!p.armor && t.overlay())) {
                continue;
            }
            spots.add(new Spot(x, y, t.part(), t.face(), radius));
            n++;
        }
    }

    private boolean usable(Texel t, boolean directional, Random r) {
        if (t == null || t.face() == Face.UP || t.face() == Face.DOWN || t.face() == p.groundFace) {
            return false;
        }
        return !directional || facing(t) > 0.3f || r.nextFloat() < 0.2f;
    }

    /** Closes the eyes: eye-row pixels that differ from the cheek tone become eyelids; masks and visors are left alone. */
    private void closeEyes(Source source) {
        int[] tone = new int[3];
        int samples = 0;
        for (int y = 13; y <= 14; y++) {
            for (int x = 9; x <= 14; x++) {
                int c = source.argb(x, y);
                if (FastColor.ARGB32.alpha(c) > 0) {
                    tone[0] += (c >> 16) & 255;
                    tone[1] += (c >> 8) & 255;
                    tone[2] += c & 255;
                    samples++;
                }
            }
        }
        if (samples == 0) {
            return;
        }
        int skin = (tone[0] / samples << 16) | (tone[1] / samples << 8) | tone[2] / samples;
        Map<Long, Integer> lids = new HashMap<>();
        for (int x = 8; x <= 15; x++) {
            int lowest = -1;
            for (int y = 11; y <= 12; y++) {
                int c = source.argb(x, y);
                if (FastColor.ARGB32.alpha(c) > 0 && distance(c, skin) > 60 && distance(source.argb(x, 13), skin) < 60) {
                    lids.put(key(x, y), mix(skin, 0x000000, 0.1f));
                    lowest = y;
                }
            }
            if (lowest >= 0) {
                lids.put(key(x, lowest), mix(skin, 0x2A1A14, 0.45f));
            }
        }
        if (lids.size() <= 8) {
            eyelids.putAll(lids);
        }
    }

    private static int distance(int a, int b) {
        int dr = ((a >> 16) & 255) - ((b >> 16) & 255);
        int dg = ((a >> 8) & 255) - ((b >> 8) & 255);
        int db = (a & 255) - (b & 255);
        return (int) Math.sqrt(dr * dr + dg * dg + db * db);
    }

    /** Web wrapped around the limbs and torso: thin pale bands that spiral a little, with gaps. */
    private int web(int rgb, Texel t, float noise) {
        if (t.part() == SkinLayout.Part.HEAD || t.face() == Face.UP || t.face() == Face.DOWN) {
            return rgb;
        }
        float band = t.fy() * 12f + t.fx() * 1.5f + (p.seed & 3);
        boolean strand = Math.floorMod((int) Math.floor(band), 3) == 0;
        if (strand && noise < 0.85f) {
            return mix(rgb, WEB, 0.85f);
        }
        return rgb;
    }

    private int frost(int rgb, Texel t, float noise, float amount) {
        // Extremities freeze first; crystals spread inward as the frost stage advances.
        float extremity = switch (t.part()) {
            case HEAD -> 0.6f;
            case RIGHT_ARM, LEFT_ARM -> 0.4f + t.fy() * 0.5f;
            case RIGHT_LEG, LEFT_LEG -> 0.3f + t.fy() * 0.6f;
            case BODY -> 0.15f;
        };
        float k = amount * (0.1f + 0.45f * extremity) * (p.armor ? 0.6f : 1f);
        if (noise < k * 0.6f) {
            return mix(rgb, ramp(FROST, 0.5f + luma(rgb) * 0.5f), 0.85f);
        }
        if (noise < k) {
            return mix(rgb, FROST[1], 0.35f);
        }
        // Cold tint everywhere else, so the body still reads as frozen between the crystals.
        return mix(rgb, 0x8FB0C8, 0.12f + amount * 0.1f);
    }

    private int wet(int rgb, Texel t, float noise, float wetness) {
        int out = desaturate(rgb, 0.4f * wetness);
        out = mix(out, multiply(out, WET_MUL), 0.55f * wetness);
        out = mix(out, WET_TINT, 0.12f * wetness);
        Face sky = p.groundFace == Face.BACK ? Face.FRONT : Face.BACK;
        if (t.face() == sky && noise > 1f - 0.06f * wetness) {
            out = mix(out, WET_SHEEN, 0.7f);
        }
        return out;
    }

    // ---- lightning figure ----

    private static final int[][] NEIGHBORS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private static Set<Long> lightningPaths(SkinLayout layout, int width, int height, long seed) {
        Set<Long> out = new HashSet<>();
        Random r = new Random(seed);
        // Trunks start on the chest, arms and legs (same box positions on skins and armor sheets).
        int[][] starts = {{20, 20}, {23, 21}, {44, 20}, {4, 20}, {36, 52}, {20, 52}};
        for (int[] st : starts) {
            int x = st[0] + r.nextInt(3);
            int y = st[1] + r.nextInt(3);
            walk(layout, out, r, x, y, 12 + r.nextInt(10), 3, width, height);
        }
        return out;
    }

    private static void walk(SkinLayout layout, Set<Long> out, Random r, int x, int y, int steps, int depth, int width, int height) {
        int dx = r.nextBoolean() ? 1 : -1;
        for (int i = 0; i < steps; i++) {
            if (x < 0 || y < 0 || x >= width || y >= height) {
                return;
            }
            Texel t = layout.locate(x, y);
            if (t == null || t.overlay()) {
                return;
            }
            out.add(((long) x << 32) | (y & 0xFFFFFFFFL));
            if (depth > 0 && r.nextFloat() < 0.18f) {
                walk(layout, out, r, x, y, steps / 2, depth - 1, width, height);
            }
            if (r.nextFloat() < 0.6f) {
                y++;
            } else {
                x += r.nextFloat() < 0.75f ? dx : -dx;
            }
        }
    }

    // ---- color helpers ----

    /** Deterministic 0..1 noise, identical on every client. */
    public static float hash(int x, int y, long seed) {
        long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (y * 0xC2B2AE3D27D4EB4FL);
        h ^= h >>> 31;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        return (h >>> 40) / (float) (1L << 24);
    }

    static float luma(int rgb) {
        return (0.299f * ((rgb >> 16) & 255) + 0.587f * ((rgb >> 8) & 255) + 0.114f * (rgb & 255)) / 255f;
    }

    static int ramp(int[] ramp, float t) {
        int i = Mth.clamp((int) (t * ramp.length), 0, ramp.length - 1);
        return ramp[i];
    }

    static int mix(int a, int b, float t) {
        t = Mth.clamp(t, 0f, 1f);
        int r = (int) Mth.lerp(t, (a >> 16) & 255, (b >> 16) & 255);
        int g = (int) Mth.lerp(t, (a >> 8) & 255, (b >> 8) & 255);
        int bl = (int) Mth.lerp(t, a & 255, b & 255);
        return (r << 16) | (g << 8) | bl;
    }

    static int multiply(int a, int b) {
        int r = ((a >> 16) & 255) * ((b >> 16) & 255) / 255;
        int g = ((a >> 8) & 255) * ((b >> 8) & 255) / 255;
        int bl = (a & 255) * (b & 255) / 255;
        return (r << 16) | (g << 8) | bl;
    }

    static int desaturate(int rgb, float amount) {
        int l = (int) (luma(rgb) * 255);
        return mix(rgb, (l << 16) | (l << 8) | l, amount);
    }
}
