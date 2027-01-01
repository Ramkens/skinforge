package dev.skinforge.model;

import java.util.Locale;

/** A vanilla body part that a custom bone copies its motion from. Pivots are in model space (Y down). */
public enum Anchor {
    HEAD(0.0F, 0.0F, 0.0F),
    BODY(0.0F, 0.0F, 0.0F),
    RIGHT_ARM(-5.0F, 2.0F, 0.0F),
    LEFT_ARM(5.0F, 2.0F, 0.0F),
    RIGHT_LEG(-1.9F, 12.0F, 0.0F),
    LEFT_LEG(1.9F, 12.0F, 0.0F);

    public final float pivotX;
    public final float pivotY;
    public final float pivotZ;

    Anchor(float pivotX, float pivotY, float pivotZ) {
        this.pivotX = pivotX;
        this.pivotY = pivotY;
        this.pivotZ = pivotZ;
    }

    /** Matches names such as left_arm, LeftArm, "Left Arm", arm_left or bipedLeftArm. Returns null if nothing fits. */
    public static Anchor fromName(String name) {
        if (name == null) {
            return null;
        }
        String key = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        if (key.startsWith("biped")) {
            key = key.substring("biped".length());
        }
        return switch (key) {
            case "head", "hat", "headwear", "helmet" -> HEAD;
            case "body", "torso", "chest", "jacket" -> BODY;
            case "rightarm", "armright", "rarm", "armr", "rightsleeve" -> RIGHT_ARM;
            case "leftarm", "armleft", "larm", "arml", "leftsleeve" -> LEFT_ARM;
            case "rightleg", "legright", "rleg", "legr", "rightpants" -> RIGHT_LEG;
            case "leftleg", "legleft", "lleg", "legl", "leftpants" -> LEFT_LEG;
            default -> null;
        };
    }
}
