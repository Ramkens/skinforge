package dev.skinforge.model;

/** A damped spring for one angle (radians). Uses small fixed steps, so it is stable at any frame rate. */
public final class SpringDamper {
    private static final float MAX_STEP = 1.0F / 120.0F;
    private static final float LIMIT = (float) Math.toRadians(100.0);

    private float value;
    private float velocity;

    public void update(float target, float stiffness, float damping, float seconds) {
        int steps = Math.max(1, (int) Math.ceil(seconds / MAX_STEP));
        float step = seconds / steps;
        for (int i = 0; i < steps; i++) {
            velocity += (stiffness * (target - value) - damping * velocity) * step;
            value += velocity * step;
        }
        if (!Float.isFinite(value) || !Float.isFinite(velocity)) {
            value = 0.0F;
            velocity = 0.0F;
        } else if (Math.abs(value) > LIMIT) {
            value = Math.copySign(LIMIT, value);
            velocity = 0.0F;
        }
    }

    public float value() {
        return value;
    }
}
