package dev.skinforge.model;

import org.joml.Vector3f;

final class QuadMath {
    private QuadMath() {
    }

    /** Outward normal of a face wound like a vanilla cuboid side. Null for faces without an area. */
    static Vector3f normal(Vector3f a, Vector3f b, Vector3f c, Vector3f d) {
        // The cross product of the diagonals also works for triangles that repeat a vertex.
        Vector3f normal = new Vector3f(c).sub(a).cross(new Vector3f(d).sub(b));
        float length = normal.length();
        return length < 1.0E-6F ? null : normal.div(length);
    }
}
