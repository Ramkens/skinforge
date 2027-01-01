package dev.skinforge.model;

import net.minecraft.client.texture.NativeImage;

/** Pixel work on skins. Safe to call from any thread, no GPU access. */
final class SkinImages {
    private SkinImages() {
    }

    /** Converts the old 64x32 layout by mirroring the right limbs, like the vanilla client does. */
    static NativeImage upgradeLegacy(NativeImage image) {
        if (image.getHeight() == image.getWidth()) {
            return image;
        }
        int width = image.getWidth();
        int s = width / 64;
        NativeImage result = new NativeImage(width, width, true);
        result.copyFrom(image);
        image.close();
        int[][] copies = {
            {4, 16, 16, 32, 4, 4}, {8, 16, 16, 32, 4, 4},
            {0, 20, 24, 32, 4, 12}, {4, 20, 16, 32, 4, 12}, {8, 20, 8, 32, 4, 12}, {12, 20, 16, 32, 4, 12},
            {44, 16, -8, 32, 4, 4}, {48, 16, -8, 32, 4, 4},
            {40, 20, 0, 32, 4, 12}, {44, 20, -8, 32, 4, 12}, {48, 20, -16, 32, 4, 12}, {52, 20, -8, 32, 4, 12}
        };
        for (int[] c : copies) {
            result.copyRect(c[0] * s, c[1] * s, c[2] * s, c[3] * s, c[4] * s, c[5] * s, true, false);
        }
        clearOpaqueHat(result, s);
        return result;
    }

    /** Old skins often have a solid background where the hat layer is; it must not cover the head. */
    private static void clearOpaqueHat(NativeImage image, int s) {
        for (int x = 32 * s; x < 64 * s; x++) {
            for (int y = 0; y < 16 * s; y++) {
                if ((image.getColorArgb(x, y) >>> 24) < 128) {
                    return;
                }
            }
        }
        image.fillRect(32 * s, 0, 32 * s, 16 * s, 0);
    }

    /** Slim (Alex) skins leave the last two columns of the arm texture empty. */
    static boolean isSlim(NativeImage image) {
        int s = image.getWidth() / 64;
        for (int x = 54 * s; x < 56 * s; x++) {
            for (int y = 20 * s; y < 32 * s; y++) {
                if (image.getColorArgb(x, y) >>> 24 != 0) {
                    return false;
                }
            }
        }
        return true;
    }
}
