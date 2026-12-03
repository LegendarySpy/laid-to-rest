package dev.garon.laidtorest.client.scene;

import com.mojang.blaze3d.platform.NativeImage;

/** NativeImage stores ABGR on this version; the painters work in ARGB. */
final class Pixels {
    private Pixels() {
    }

    static int get(NativeImage image, int x, int y) {
        return swap(image.getPixelRGBA(x, y));
    }

    static void set(NativeImage image, int x, int y, int argb) {
        image.setPixelRGBA(x, y, swap(argb));
    }

    private static int swap(int c) {
        return (c & 0xFF00FF00) | ((c & 0xFF) << 16) | ((c >> 16) & 0xFF);
    }
}
