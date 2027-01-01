package dev.skinforge.model;

import dev.skinforge.SkinForgeException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

class BbModelParserTest {
    @Test
    void readsAPlayerAndLiftsNestedLimbs() throws Exception {
        CustomPlayerModel model = BbModelParser.parse(TestModels.steve());
        for (Anchor anchor : Anchor.values()) {
            assertTrue(model.hasAnchor(anchor), anchor.name());
        }
        assertEquals(36, model.quadCount());
        assertTrue(model.findBone("Body").children.isEmpty(), "arms must not inherit the body's motion twice");
        assertArrayEquals(new float[]{-8, -8, -4, 8, 24, 4}, model.bounds(), 1.0E-4F);

        Bone rightArm = model.findBone("Right Arm");
        assertEquals(Anchor.RIGHT_ARM, rightArm.anchor);
        assertEquals(-5.0F, rightArm.pivotX);
        assertEquals(2.0F, rightArm.pivotY);
        assertEquals(1, model.textures().size());
        assertTrue(AssetFiles.isPng(model.textures().getFirst().png()));
    }

    @Test
    void mapsExplicitFaceUvAndRotation() throws Exception {
        String cube = """
            {"uuid":"a","from":[0,0,0],"to":[2,2,2],"box_uv":false,"faces":{
              "north":{"uv":[0,0,32,16],"texture":0},
              "south":{"uv":[0,0,32,16],"rotation":90,"texture":0},
              "up":{"uv":[0,0,8,8],"texture":null}}}""";
        CustomPlayerModel model = BbModelParser.parse(TestModels.project(cube, "\"a\""));
        assertEquals(2, model.quadCount(), "a face with texture null is invisible");
        Quad north = model.bones().getFirst().quads().get(0).getFirst();
        assertEquals(-1.0F, north.normalZ(), 1.0E-5F);
        // First vertex is the top right corner seen from outside: Blockbench x=0, model y=22.
        assertArrayEquals(new float[]{0, 22, 0}, new float[]{north.positions()[0], north.positions()[1], north.positions()[2]}, 1.0E-5F);
        assertArrayEquals(new float[]{0.5F, 0, 0, 0, 0, 0.25F, 0.5F, 0.25F}, north.uvs(), 1.0E-5F);
        Quad south = model.bones().getFirst().quads().get(0).get(1);
        // Turned clockwise: the top right corner now shows the picture's top left.
        assertArrayEquals(new float[]{0, 0, 0, 0.25F, 0.5F, 0.25F, 0.5F, 0}, south.uvs(), 1.0E-5F);
    }

    @Test
    void appliesCubeRotationAndInflate() throws Exception {
        String cube = TestModels.cube("a", new double[]{-1, 0, -1}, new double[]{1, 10, 1}, 0, 0, ",\"rotation\":[90,0,0],\"inflate\":1");
        float[] bounds = BbModelParser.parse(TestModels.project(cube, "\"a\"")).bounds();
        // +90 degrees around X in Blockbench tips the top towards +Z.
        assertArrayEquals(new float[]{-2, 22, -1, 2, 26, 11}, bounds, 1.0E-4F);
    }

    @Test
    void recognisesPhysicsChains() throws Exception {
        String elements = TestModels.cube("a", new double[]{-1, 10, 2}, new double[]{1, 12, 6}, 0, 0, "") + ","
            + TestModels.cube("b", new double[]{-1, 10, 6}, new double[]{1, 12, 10}, 0, 0, "");
        String outliner = TestModels.group("body", "[0,24,0]", "[0,0,0]",
            TestModels.group("tail", "[0,11,2]", "[10,0,0]", "\"a\"," + TestModels.group("tail_2", "[0,11,6]", "[0,0,0]", "\"b\"")));
        CustomPlayerModel model = BbModelParser.parse(TestModels.project(elements, outliner));
        Bone tail = model.findBone("tail");
        assertEquals(PhysicsKind.TAIL, tail.physics);
        assertEquals(Math.toRadians(-10), tail.pitch, 1.0E-6);
        assertEquals(1, model.findBone("tail_2").physicsDepth);
        assertTrue(model.hasPhysics());
    }

    @Test
    void readsBlockbench5Groups() throws Exception {
        String json = """
            {"meta":{"format_version":"5.0","model_format":"free"},"resolution":{"width":16,"height":16},
             "elements":[{"uuid":"c","from":[0,0,0],"to":[1,1,1],"faces":{"up":{"uv":[0,0,1,1],"texture":0}}}],
             "groups":[{"uuid":"g","name":"head","origin":[0,20,0]}],
             "outliner":[{"uuid":"g","children":["c"]}]}""";
        CustomPlayerModel model = BbModelParser.parse(json);
        assertEquals(4.0F, model.findBone("head").pivotY);
        assertTrue(model.hasAnchor(Anchor.HEAD));
    }

    @Test
    void usesVanillaJointWhenTheGroupWasNeverPlaced() throws Exception {
        String cube = TestModels.cube("a", new double[]{4, 12, -2}, new double[]{8, 24, 2}, 0, 0, "");
        CustomPlayerModel model = BbModelParser.parse(TestModels.project(cube, TestModels.group("right_arm", "[0,0,0]", "[0,0,0]", "\"a\"")));
        assertEquals(Anchor.RIGHT_ARM.pivotX, model.findBone("right_arm").pivotX);
        assertEquals(Anchor.RIGHT_ARM.pivotY, model.findBone("right_arm").pivotY);
    }

    @Test
    void readsMeshesWithUnsortedCorners() throws Exception {
        String mesh = """
            {"uuid":"m","type":"mesh","origin":[0,8,0],"rotation":[0,0,0],
             "vertices":{"a":[0,0,0],"b":[4,0,0],"c":[0,4,0],"d":[4,4,0]},
             "faces":{"f":{"uv":{"a":[0,16],"b":[16,16],"c":[0,0],"d":[16,0]},"vertices":["a","b","c","d"],"texture":0},
                      "t":{"uv":{"a":[0,0]},"vertices":["a","b","d"],"texture":0}}}""";
        CustomPlayerModel model = BbModelParser.parse(TestModels.project(mesh, "\"m\""));
        assertEquals(2, model.quadCount());
        Quad quad = model.bones().getFirst().quads().get(0).getFirst();
        // Neighbouring corners share an edge, so the outline must never cross the diagonal.
        for (int i = 0; i < 4; i++) {
            int next = (i + 1) % 4;
            double dx = quad.positions()[i * 3] - quad.positions()[next * 3];
            double dy = quad.positions()[i * 3 + 1] - quad.positions()[next * 3 + 1];
            assertEquals(4.0, Math.hypot(dx, dy), 1.0E-4);
        }
        assertEquals(1.0F, Math.abs(quad.normalZ()), 1.0E-4F);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "", "null", "[]", "{}", "{\"elements\":[]}", "{ broken", "{\"elements\":[],\"outliner\":[]}",
        "{\"elements\":{},\"outliner\":[]}", "{\"elements\":[1],\"outliner\":[]}",
        "{\"elements\":[{\"uuid\":\"a\",\"from\":[\"x\"],\"to\":[1],\"faces\":{\"up\":{\"uv\":[0,0,1,1]}}}],\"outliner\":[\"a\"]}",
        "{\"elements\":[{\"uuid\":\"a\",\"from\":[1e99,0,0],\"faces\":{\"up\":{\"uv\":[0,0,1,1]}}}],\"outliner\":[\"a\"]}"
    })
    void brokenFilesGiveAReadableError(String json) {
        assertThrows(SkinForgeException.class, () -> BbModelParser.parse(json));
    }

    @Test
    void refusesEndlessNesting() {
        String deep = "{\"children\":[".repeat(20_000) + "]}".repeat(20_000);
        assertThrows(SkinForgeException.class, () -> BbModelParser.parse(TestModels.project("", deep)));
    }
}
