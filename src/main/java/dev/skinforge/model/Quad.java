package dev.skinforge.model;

/**
 * One face. Positions are in pixels in vanilla model space (Y down, 24 = feet), UVs are 0..1.
 * Triangles repeat their last vertex.
 */
public record Quad(float[] positions, float[] uvs, float normalX, float normalY, float normalZ, int texture) {
    public Quad {
        if (positions.length != 12 || uvs.length != 8) {
            throw new IllegalArgumentException("A quad needs 4 vertices");
        }
    }
}
