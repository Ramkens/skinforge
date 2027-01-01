package dev.skinforge.config;

/** A model or skin from the cache plus the way it should be displayed. Serialised with Gson. */
public class Assignment {
    public static final float MIN_SCALE = 0.25F;
    public static final float MAX_SCALE = 3.0F;
    public static final float MIN_Y_OFFSET = -2.0F;
    public static final float MAX_Y_OFFSET = 2.0F;

    /** File name inside the cache directory, or null when nothing is selected. */
    public String asset;
    public float scale = 1.0F;
    /** Vertical offset in blocks. */
    public float yOffset = 0.0F;
    /** 0 = normal world lighting, 1 = fully lit in the dark. */
    public float glow = 0.0F;

    public Assignment() {
    }

    public Assignment(String asset) {
        this.asset = asset;
    }

    public boolean hasAsset() {
        return asset != null && !asset.isBlank();
    }

    public void resetDisplay() {
        scale = 1.0F;
        yOffset = 0.0F;
        glow = 0.0F;
    }

    void sanitize() {
        if (asset != null && asset.isBlank()) {
            asset = null;
        }
        scale = clamp(scale, MIN_SCALE, MAX_SCALE, 1.0F);
        yOffset = clamp(yOffset, MIN_Y_OFFSET, MAX_Y_OFFSET, 0.0F);
        glow = clamp(glow, 0.0F, 1.0F, 0.0F);
    }

    private static float clamp(float value, float min, float max, float fallback) {
        return Float.isFinite(value) ? Math.max(min, Math.min(max, value)) : fallback;
    }
}
