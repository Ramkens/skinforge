package dev.skinforge.model;

import java.util.List;

/** Swing state of all physics bones of one player. */
public final class ModelPhysics {
    private static final float MAX_FRAME = 0.1F;

    /** Player motion relative to the body: blocks per tick, yaw rate in degrees per second. */
    public record Motion(float forward, float sideways, float vertical, float yawRate) {
        public static final Motion NONE = new Motion(0.0F, 0.0F, 0.0F, 0.0F);
    }

    private final CustomPlayerModel model;
    private final SpringDamper[] pitch;
    private final SpringDamper[] sway;
    private float seconds;

    public ModelPhysics(CustomPlayerModel model) {
        this.model = model;
        int size = model.bones().size();
        this.pitch = new SpringDamper[size];
        this.sway = new SpringDamper[size];
        for (Bone bone : model.bones()) {
            if (bone.physics != null) {
                pitch[bone.index] = new SpringDamper();
                sway[bone.index] = new SpringDamper();
            }
        }
    }

    public CustomPlayerModel model() {
        return model;
    }

    public void update(Motion motion, float frameSeconds) {
        float dt = Math.min(MAX_FRAME, frameSeconds);
        if (dt <= 0.0F) {
            return;
        }
        seconds += dt;
        List<Bone> bones = model.bones();
        for (Bone bone : bones) {
            PhysicsKind kind = bone.physics;
            if (kind == null) {
                continue;
            }
            // Bones further down a chain are softer and bend less on their own.
            float soft = 1.0F / (1.0F + 0.35F * bone.physicsDepth);
            float lean = clamp(motion.forward() * 150.0F - motion.vertical() * 50.0F, -25.0F, 65.0F) * kind.lean * soft;
            float side = clamp(motion.yawRate() * 0.10F + motion.sideways() * 100.0F, -45.0F, 45.0F) * soft;
            float idle = (float) Math.sin(seconds * 1.6F - bone.physicsDepth * 0.7F) * 2.0F;

            pitch[bone.index].update((float) Math.toRadians(lean + idle * 0.5F), kind.stiffness * soft, kind.damping * soft, dt);
            sway[bone.index].update((float) Math.toRadians(kind.yawSway ? idle * 2.0F - side : side * 0.5F), kind.stiffness * soft, kind.damping * soft, dt);
        }
    }

    public float pitch(Bone bone) {
        return pitch[bone.index] == null ? 0.0F : pitch[bone.index].value();
    }

    public float yaw(Bone bone) {
        return bone.physics != null && bone.physics.yawSway ? sway[bone.index].value() : 0.0F;
    }

    public float roll(Bone bone) {
        return bone.physics != null && !bone.physics.yawSway ? sway[bone.index].value() : 0.0F;
    }

    private static float clamp(float value, float min, float max) {
        return Float.isFinite(value) ? Math.max(min, Math.min(max, value)) : 0.0F;
    }
}
