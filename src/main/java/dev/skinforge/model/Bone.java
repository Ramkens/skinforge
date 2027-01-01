package dev.skinforge.model;

import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A node of the model tree. Coordinates are absolute, rotation happens around the pivot. */
public final class Bone {
    public final String name;
    public float pivotX;
    public float pivotY;
    public float pivotZ;
    /** Rest rotation in radians. */
    public float pitch;
    public float yaw;
    public float roll;
    public Anchor anchor;
    public PhysicsKind physics;
    /** Position in {@link CustomPlayerModel#bones()}. */
    public int index;
    /** Number of swinging ancestors, so that longer chains react later. */
    public int physicsDepth;
    /** Static transform of former parents, for anchored bones lifted to the top level. Null = identity. */
    public Matrix4f parentRest;
    public final List<Bone> children = new ArrayList<>();
    private final Map<Integer, List<Quad>> quads = new LinkedHashMap<>();

    public Bone(String name) {
        this.name = name;
    }

    public void addQuad(Quad quad) {
        quads.computeIfAbsent(quad.texture(), key -> new ArrayList<>()).add(quad);
    }

    /** Faces grouped by texture index. */
    public Map<Integer, List<Quad>> quads() {
        return quads;
    }

    public Matrix4f restMatrix() {
        return new Matrix4f()
            .translate(pivotX, pivotY, pivotZ)
            .rotateZYX(roll, yaw, pitch)
            .translate(-pivotX, -pivotY, -pivotZ);
    }
}
