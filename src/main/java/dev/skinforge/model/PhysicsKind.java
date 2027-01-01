package dev.skinforge.model;

import java.util.Locale;
import java.util.regex.Pattern;

/** Extra bones that swing. The direction tells which way the bone leans when the player runs forward. */
public enum PhysicsKind {
    TAIL("tail", 60.0F, 7.0F, 0.9F, true),
    HANGING("cape|cloak|scarf|ribbon|hair|ponytail|braid", 50.0F, 7.5F, 1.0F, false),
    EAR("ear|ears", 130.0F, 11.0F, -0.45F, false);

    private final Pattern pattern;
    public final float stiffness;
    public final float damping;
    public final float lean;
    /** Tails swing around the vertical axis, hanging cloth rolls. */
    public final boolean yawSway;

    PhysicsKind(String words, float stiffness, float damping, float lean, boolean yawSway) {
        this.pattern = Pattern.compile("(?:left|right|l|r)?(?:" + words + ")(?:left|right|l|r)?(?:base|tip|end|mid|segment|seg|part)?");
        this.stiffness = stiffness;
        this.damping = damping;
        this.lean = lean;
        this.yawSway = yawSway;
    }

    public static PhysicsKind fromName(String name) {
        if (name == null) {
            return null;
        }
        String key = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        for (PhysicsKind kind : values()) {
            if (kind.pattern.matcher(key).matches()) {
                return kind;
            }
        }
        return null;
    }
}
