package dev.skinforge.model;

import dev.skinforge.SkinForgeException;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** A parsed model: a light tree of bones and faces with no dependency on game classes. */
public final class CustomPlayerModel {
    public static final int MAX_QUADS = 100_000;

    /** A texture shipped with the model. {@code png} is null when it has to come from elsewhere. */
    public record EmbeddedTexture(String name, byte[] png) {
    }

    private final List<Bone> roots;
    private final List<Bone> bones = new ArrayList<>();
    private final List<EmbeddedTexture> textures;
    private final int quadCount;
    private final boolean physics;

    private CustomPlayerModel(List<Bone> roots, List<EmbeddedTexture> textures) throws SkinForgeException {
        this.roots = List.copyOf(roots);
        this.textures = List.copyOf(textures);
        for (Bone root : roots) {
            index(root, 0);
        }
        this.quadCount = bones.stream().flatMap(bone -> bone.quads().values().stream()).mapToInt(List::size).sum();
        this.physics = bones.stream().anyMatch(bone -> bone.physics != null);
        if (quadCount == 0) {
            throw new SkinForgeException("skinforge.error.model_empty");
        }
        if (quadCount > MAX_QUADS) {
            throw new SkinForgeException("skinforge.error.model_too_complex", quadCount, MAX_QUADS);
        }
    }

    /**
     * Assigns anchors and physics by bone name, then lifts anchored bones out of their parents.
     * Vanilla limbs all move relative to the whole player, so a nested arm must not also inherit
     * the body's motion.
     */
    public static CustomPlayerModel build(List<Bone> tree, List<EmbeddedTexture> textures) throws SkinForgeException {
        List<Bone> roots = new ArrayList<>();
        for (Bone bone : tree) {
            roots.add(bone);
            resolve(bone, null, new Matrix4f(), roots);
        }
        return new CustomPlayerModel(roots, textures);
    }

    /** @return true when the bone was lifted to the top level and must leave its parent */
    private static boolean resolve(Bone bone, Anchor inherited, Matrix4f parentRest, List<Bone> roots) {
        Anchor own = Anchor.fromName(bone.name);
        boolean lifted = false;
        if (own != null && own != inherited) {
            bone.anchor = own;
            if (bone.pivotX == 0.0F && bone.pivotY == 24.0F && bone.pivotZ == 0.0F) {
                // Blockbench leaves new groups at the world origin; use the vanilla joint instead.
                bone.pivotX = own.pivotX;
                bone.pivotY = own.pivotY;
                bone.pivotZ = own.pivotZ;
            }
            if (!isIdentity(parentRest)) {
                bone.parentRest = new Matrix4f(parentRest);
            }
            lifted = true;
        } else {
            bone.physics = PhysicsKind.fromName(bone.name);
        }

        Anchor effective = bone.anchor != null ? bone.anchor : inherited;
        Matrix4f rest = new Matrix4f(parentRest).mul(bone.restMatrix());
        bone.children.removeIf(child -> {
            boolean move = resolve(child, effective, rest, roots);
            if (move) {
                roots.add(child);
            }
            return move;
        });
        return lifted;
    }

    private static boolean isIdentity(Matrix4f matrix) {
        return matrix.equals(new Matrix4f(), 1.0E-5F);
    }

    private void index(Bone bone, int physicsDepth) {
        bone.index = bones.size();
        bone.physicsDepth = physicsDepth;
        bones.add(bone);
        for (Bone child : bone.children) {
            index(child, bone.physics != null ? physicsDepth + 1 : physicsDepth);
        }
    }

    public List<Bone> roots() {
        return roots;
    }

    /** Every bone, parents before children. */
    public List<Bone> bones() {
        return bones;
    }

    public List<EmbeddedTexture> textures() {
        return textures;
    }

    public int quadCount() {
        return quadCount;
    }

    public Bone findBone(String name) {
        return bones.stream().filter(bone -> bone.name.equals(name)).findFirst().orElse(null);
    }

    public boolean hasAnchor(Anchor anchor) {
        return roots.stream().anyMatch(bone -> bone.anchor == anchor);
    }

    public boolean hasPhysics() {
        return physics;
    }

    /** Total size of all faces, used in tests and logs: {minX, minY, minZ, maxX, maxY, maxZ}. */
    public float[] bounds() {
        float[] bounds = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        for (Bone bone : bones) {
            for (Map.Entry<Integer, List<Quad>> entry : bone.quads().entrySet()) {
                for (Quad quad : entry.getValue()) {
                    for (int i = 0; i < 12; i++) {
                        int axis = i % 3;
                        bounds[axis] = Math.min(bounds[axis], quad.positions()[i]);
                        bounds[axis + 3] = Math.max(bounds[axis + 3], quad.positions()[i]);
                    }
                }
            }
        }
        return bounds;
    }
}
