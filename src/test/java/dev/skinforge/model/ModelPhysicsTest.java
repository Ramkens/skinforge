package dev.skinforge.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ModelPhysicsTest {
    @Test
    void springSettlesOnItsTarget() {
        SpringDamper spring = new SpringDamper();
        float highest = 0.0F;
        for (int i = 0; i < 300; i++) {
            spring.update(0.5F, 60.0F, 7.0F, 1.0F / 60.0F);
            highest = Math.max(highest, spring.value());
        }
        assertEquals(0.5F, spring.value(), 1.0E-3F);
        assertTrue(highest > 0.52F, "it should overshoot a little, otherwise it looks stiff");
    }

    @Test
    void staysStableAtAnyFrameRate() {
        for (float dt : new float[]{0.001F, 0.02F, 0.1F, 2.0F}) {
            SpringDamper spring = new SpringDamper();
            for (int i = 0; i < 2000; i++) {
                spring.update(i % 20 < 10 ? 1.0F : -1.0F, 130.0F, 11.0F, dt);
                assertTrue(Math.abs(spring.value()) < 2.0F);
            }
        }
    }

    @Test
    void runningLiftsTheTailAndBendsEarsBack() throws Exception {
        String elements = TestModels.cube("a", new double[]{0, 0, 0}, new double[]{1, 1, 1}, 0, 0, "") + ","
            + TestModels.cube("b", new double[]{0, 0, 0}, new double[]{1, 1, 1}, 0, 0, "");
        CustomPlayerModel model = BbModelParser.parse(TestModels.project(elements,
            TestModels.group("tail", "[0,10,2]", "[0,0,0]", "\"a\"") + "," + TestModels.group("left_ear", "[0,32,0]", "[0,0,0]", "\"b\"")));
        ModelPhysics physics = new ModelPhysics(model);
        for (int i = 0; i < 120; i++) {
            physics.update(new ModelPhysics.Motion(0.28F, 0, 0, 0), 1.0F / 60.0F);
        }
        assertTrue(physics.pitch(model.findBone("tail")) > 0.3F);
        assertTrue(physics.pitch(model.findBone("left_ear")) < -0.1F);
        physics.update(new ModelPhysics.Motion(Float.NaN, 0, 0, Float.POSITIVE_INFINITY), 1.0F);
        assertTrue(Float.isFinite(physics.yaw(model.findBone("tail"))));
    }

    @Test
    void matchesOnlyRealPhysicsNames() {
        assertEquals(PhysicsKind.TAIL, PhysicsKind.fromName("tail3"));
        assertEquals(PhysicsKind.EAR, PhysicsKind.fromName("RightEar"));
        assertEquals(PhysicsKind.HANGING, PhysicsKind.fromName("scarf_end"));
        assertNull(PhysicsKind.fromName("beard"));
        assertNull(PhysicsKind.fromName("gear"));
        assertNull(PhysicsKind.fromName("tailor"));
    }
}
