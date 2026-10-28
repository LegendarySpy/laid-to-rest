package dev.garon.laidtorest.client.scene;

import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** Maps a skin (64x64) or armor (64x32) texel to the body face it paints. */
public final class SkinLayout {
    public enum Part { HEAD, BODY, RIGHT_ARM, LEFT_ARM, RIGHT_LEG, LEFT_LEG }

    /** Face of a box in the standing model: FRONT faces where the player looked, UP toward the sky when standing. */
    public enum Face { UP, DOWN, RIGHT, FRONT, LEFT, BACK }

    /** A texel's place on the body: along 0 (head) to 1 (feet), across -1 (right hand) to 1 (left). */
    public record Texel(Part part, Face face, float along, float across, float fx, float fy, boolean overlay) {
    }

    private record Box(Part part, int u, int v, int w, int h, int d, float top, float bottom, float across, boolean overlay) {
    }

    private final List<Box> boxes;

    private SkinLayout(List<Box> boxes) {
        this.boxes = boxes;
    }

    public static SkinLayout skin(boolean slim) {
        int a = slim ? 3 : 4;
        List<Box> b = new ArrayList<>();
        addPair(b, Part.HEAD, 0, 0, 32, 0, 8, 8, 8, 0f, 0.25f, 0f);
        addPair(b, Part.BODY, 16, 16, 16, 32, 8, 12, 4, 0.25f, 0.625f, 0f);
        addPair(b, Part.RIGHT_ARM, 40, 16, 40, 32, a, 12, 4, 0.25f, 0.625f, -0.85f);
        addPair(b, Part.LEFT_ARM, 32, 48, 48, 48, a, 12, 4, 0.25f, 0.625f, 0.85f);
        addPair(b, Part.RIGHT_LEG, 0, 16, 0, 32, 4, 12, 4, 0.625f, 1f, -0.3f);
        addPair(b, Part.LEFT_LEG, 16, 48, 0, 48, 4, 12, 4, 0.625f, 1f, 0.3f);
        return new SkinLayout(b);
    }

    /** Humanoid armor sheets: one box per part; left limbs mirror the right ones. */
    public static SkinLayout armor() {
        List<Box> b = new ArrayList<>();
        b.add(new Box(Part.HEAD, 0, 0, 8, 8, 8, 0f, 0.25f, 0f, false));
        b.add(new Box(Part.HEAD, 32, 0, 8, 8, 8, 0f, 0.25f, 0f, true));
        b.add(new Box(Part.BODY, 16, 16, 8, 12, 4, 0.25f, 0.625f, 0f, false));
        b.add(new Box(Part.RIGHT_ARM, 40, 16, 4, 12, 4, 0.25f, 0.625f, -0.85f, false));
        b.add(new Box(Part.RIGHT_LEG, 0, 16, 4, 12, 4, 0.625f, 1f, -0.3f, false));
        return new SkinLayout(b);
    }

    private static void addPair(List<Box> b, Part part, int u, int v, int ou, int ov, int w, int h, int d, float top, float bottom, float across) {
        b.add(new Box(part, u, v, w, h, d, top, bottom, across, false));
        b.add(new Box(part, ou, ov, w, h, d, top, bottom, across, true));
    }

    public @Nullable Texel locate(int x, int y) {
        for (Box box : boxes) {
            Texel t = locate(box, x, y);
            if (t != null) {
                return t;
            }
        }
        return null;
    }

    private static @Nullable Texel locate(Box b, int x, int y) {
        int lx = x - b.u;
        int ly = y - b.v;
        if (lx < 0 || ly < 0 || lx >= 2 * (b.d + b.w) || ly >= b.d + b.h) {
            return null;
        }
        float span = b.bottom - b.top;
        if (ly < b.d) {
            if (lx >= b.d && lx < b.d + b.w) {
                return new Texel(b.part, Face.UP, b.top, b.across + side(lx - b.d, b.w), (lx - b.d + 0.5f) / b.w, (ly + 0.5f) / b.d, b.overlay);
            }
            if (lx >= b.d + b.w && lx < b.d + 2 * b.w) {
                return new Texel(b.part, Face.DOWN, b.bottom, b.across + side(lx - b.d - b.w, b.w), (lx - b.d - b.w + 0.5f) / b.w,
                    (ly + 0.5f) / b.d, b.overlay);
            }
            return null;
        }
        float fy = (ly - b.d + 0.5f) / b.h;
        float along = b.top + span * fy;
        if (lx < b.d) {
            return new Texel(b.part, Face.RIGHT, along, b.across - 0.15f, (lx + 0.5f) / b.d, fy, b.overlay);
        }
        if (lx < b.d + b.w) {
            return new Texel(b.part, Face.FRONT, along, b.across + side(lx - b.d, b.w), (lx - b.d + 0.5f) / b.w, fy, b.overlay);
        }
        if (lx < 2 * b.d + b.w) {
            return new Texel(b.part, Face.LEFT, along, b.across + 0.15f, (lx - b.d - b.w + 0.5f) / b.d, fy, b.overlay);
        }
        return new Texel(b.part, Face.BACK, along, b.across - side(lx - 2 * b.d - b.w, b.w), (lx - 2 * b.d - b.w + 0.5f) / b.w, fy, b.overlay);
    }

    private static float side(int i, int w) {
        return ((i + 0.5f) / w - 0.5f) * 0.3f;
    }
}
