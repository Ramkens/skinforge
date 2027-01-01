package dev.skinforge.model;

import dev.skinforge.SkinForgeException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

class ObjModelParserTest {
    @Test
    void readsPartsIndicesAndUnits() throws Exception {
        CustomPlayerModel model = ObjModelParser.parse("""
            # two blocks tall, so block units
            mtllib hero.mtl
            o head
            v 0 1.5 0
            v 0.5 1.5 0
            v 0.5 2 0
            v 0 2 0
            vt 0 0
            vt 1 0
            vt 1 1
            vt 0 1
            vn 0 0 1
            f 1/1/1 2/2/1 3/3/1 4/4/1
            g left_leg
            v 0 0 0
            v 0.5 0 0
            v 0.5 0.5 0
            f -3//1 -2//1 -1//1
            """);
        assertTrue(model.hasAnchor(Anchor.HEAD));
        assertTrue(model.hasAnchor(Anchor.LEFT_LEG));
        assertEquals(2, model.quadCount());
        assertArrayEquals(new float[]{-8, -8, 0, 0, 24, 0}, model.bounds(), 1.0E-4F);
        Quad face = model.findBone("head").quads().get(0).getFirst();
        assertEquals(1.0F, face.normalZ(), 1.0E-5F);
        assertArrayEquals(new float[]{0, 1, 1, 1, 1, 0, 0, 0}, face.uvs(), 1.0E-5F);
        assertEquals(12.0F, model.findBone("left_leg").pivotY);
    }

    @Test
    void scalesHugeModelsAndSplitsPolygons() throws Exception {
        CustomPlayerModel model = ObjModelParser.parse("v 0 0 0\nv 100 0 0\nv 100 400 0\nv 50 500 0\nv 0 400 0\nf 1 2 3 4 5\n");
        assertEquals(3, model.quadCount());
        float[] bounds = model.bounds();
        assertEquals(32.0F, bounds[4] - bounds[1], 1.0E-3F);
    }

    @Test
    void findsMaterials() {
        assertEquals("my hero.mtl", ObjModelParser.materialLibrary("# x\nmtllib my hero.mtl\n"));
        assertEquals("tex/hero.png", ObjModelParser.diffuseTexture("newmtl a\n  map_Kd tex/hero.png\n"));
        assertNull(ObjModelParser.materialLibrary("v 0 0 0"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "hello", "v 1 2", "v a b c", "v 0 0 0\nf 1 2 3", "v 0 0 0\nv 1 0 0\nv 0 1 0\nf 0 1 2", "v NaN 0 0", "v 0 0 0\nf 1 1 1"})
    void brokenFilesGiveAReadableError(String text) {
        assertThrows(SkinForgeException.class, () -> ObjModelParser.parse(text));
    }
}
