package dev.skinforge.model;

import dev.skinforge.SkinForgeException;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Basic Wavefront .obj reader: v, vt, f, o and g. Objects and groups become bones, so parts named
 * head, left_arm and so on are animated. Y is up and the model faces -Z, as Blockbench exports it.
 */
public final class ObjModelParser {
    /** Models shorter than this are assumed to be in blocks, not pixels. */
    private static final float BLOCK_UNITS_LIMIT = 4.0F;
    private static final float PLAYER_HEIGHT = 32.0F;
    private static final float MAX_HEIGHT = 96.0F;

    private final List<float[]> vertices = new ArrayList<>();
    private final List<float[]> uvs = new ArrayList<>();
    private final Map<String, List<int[][]>> parts = new LinkedHashMap<>();
    private String current = "skinforge_root";
    private int triangles;

    private ObjModelParser() {
    }

    public static CustomPlayerModel parse(String text) throws SkinForgeException {
        ObjModelParser parser = new ObjModelParser();
        int lineNumber = 0;
        // A trailing backslash continues the line.
        for (String line : text.replace("\\\r\n", " ").replace("\\\n", " ").split("\\R")) {
            lineNumber++;
            try {
                parser.readLine(line);
            } catch (NumberFormatException | IndexOutOfBoundsException e) {
                throw new SkinForgeException(e, "skinforge.error.obj_invalid", lineNumber);
            }
        }
        return parser.build();
    }

    /** Name of the first mtllib file, or null. */
    public static String materialLibrary(String text) {
        return text.lines().map(String::strip).filter(line -> line.startsWith("mtllib "))
            .map(line -> line.substring(7).strip()).findFirst().orElse(null);
    }

    /** Path of the first map_Kd texture in an .mtl file, or null. */
    public static String diffuseTexture(String mtl) {
        return mtl.lines().map(String::strip).filter(line -> line.startsWith("map_Kd "))
            .map(line -> line.substring(7).strip()).findFirst().orElse(null);
    }

    private void readLine(String raw) throws SkinForgeException {
        int comment = raw.indexOf('#');
        String line = (comment >= 0 ? raw.substring(0, comment) : raw).strip();
        if (line.isEmpty()) {
            return;
        }
        String[] parts = line.split("\\s+");
        switch (parts[0]) {
            case "v" -> vertices.add(new float[]{number(parts[1]), number(parts[2]), number(parts[3])});
            case "vt" -> uvs.add(new float[]{number(parts[1]), parts.length > 2 ? number(parts[2]) : 0.0F});
            case "o", "g" -> {
                if (parts.length > 1) {
                    current = line.substring(1).strip();
                }
            }
            case "f" -> readFace(parts);
            default -> {
                // Normals are recomputed, materials and smoothing are not used.
            }
        }
    }

    private void readFace(String[] tokens) throws SkinForgeException {
        int count = tokens.length - 1;
        if (count < 3) {
            return;
        }
        int[][] corners = new int[count][];
        for (int i = 0; i < count; i++) {
            String[] indices = tokens[i + 1].split("/", -1);
            int vertex = index(indices[0], vertices.size());
            int uv = indices.length > 1 && !indices[1].isEmpty() ? index(indices[1], uvs.size()) : -1;
            corners[i] = new int[]{vertex, uv};
        }
        List<int[][]> faces = parts.computeIfAbsent(current, key -> new ArrayList<>());
        if (count == 4) {
            faces.add(corners);
            triangles++;
        } else {
            for (int i = 1; i < count - 1; i++) {
                faces.add(new int[][]{corners[0], corners[i], corners[i + 1], corners[i + 1]});
                triangles++;
            }
        }
        if (triangles > CustomPlayerModel.MAX_QUADS) {
            throw new SkinForgeException("skinforge.error.model_too_complex", triangles, CustomPlayerModel.MAX_QUADS);
        }
    }

    private CustomPlayerModel build() throws SkinForgeException {
        if (parts.isEmpty()) {
            throw new SkinForgeException("skinforge.error.model_empty");
        }
        float minY = Float.MAX_VALUE;
        float maxY = -Float.MAX_VALUE;
        for (float[] vertex : vertices) {
            minY = Math.min(minY, vertex[1]);
            maxY = Math.max(maxY, vertex[1]);
        }
        float height = maxY - minY;
        float scale = height <= BLOCK_UNITS_LIMIT ? 16.0F : 1.0F;
        if (height > 1.0E-4F && (height * scale > MAX_HEIGHT || height * scale < BLOCK_UNITS_LIMIT)) {
            scale = PLAYER_HEIGHT / height;
        }

        List<Bone> bones = new ArrayList<>();
        for (Map.Entry<String, List<int[][]>> part : parts.entrySet()) {
            Bone bone = new Bone(part.getKey());
            bone.pivotY = 24.0F;
            for (int[][] face : part.getValue()) {
                addFace(bone, face, scale);
            }
            if (PhysicsKind.fromName(bone.name) != null) {
                placePhysicsPivot(bone);
            }
            bones.add(bone);
        }
        return CustomPlayerModel.build(bones, List.of());
    }

    private void addFace(Bone bone, int[][] face, float scale) {
        float[] positions = new float[12];
        float[] faceUvs = new float[8];
        Vector3f[] points = new Vector3f[4];
        for (int i = 0; i < 4; i++) {
            float[] vertex = vertices.get(face[i][0]);
            points[i] = new Vector3f(-vertex[0] * scale, 24.0F - vertex[1] * scale, vertex[2] * scale);
            positions[i * 3] = points[i].x;
            positions[i * 3 + 1] = points[i].y;
            positions[i * 3 + 2] = points[i].z;
            if (face[i][1] >= 0) {
                float[] uv = uvs.get(face[i][1]);
                faceUvs[i * 2] = uv[0];
                faceUvs[i * 2 + 1] = 1.0F - uv[1];
            }
        }
        Vector3f normal = QuadMath.normal(points[0], points[1], points[2], points[3]);
        if (normal != null) {
            bone.addQuad(new Quad(positions, faceUvs, normal.x, normal.y, normal.z, 0));
        }
    }

    /** .obj has no pivots, so swing around the point of the part that is closest to the torso. */
    private static void placePhysicsPivot(Bone bone) {
        float best = Float.MAX_VALUE;
        for (List<Quad> quads : bone.quads().values()) {
            for (Quad quad : quads) {
                for (int i = 0; i < 12; i += 3) {
                    float x = quad.positions()[i];
                    float y = quad.positions()[i + 1];
                    float z = quad.positions()[i + 2];
                    float distance = x * x + (y - 6.0F) * (y - 6.0F) + z * z;
                    if (distance < best) {
                        best = distance;
                        bone.pivotX = x;
                        bone.pivotY = y;
                        bone.pivotZ = z;
                    }
                }
            }
        }
    }

    private static int index(String token, int size) {
        int value = Integer.parseInt(token);
        int index = value < 0 ? size + value : value - 1;
        if (value == 0 || index < 0 || index >= size) {
            throw new IndexOutOfBoundsException("Index " + value + " of " + size);
        }
        return index;
    }

    private static float number(String token) {
        float value = Float.parseFloat(token);
        if (!Float.isFinite(value)) {
            throw new NumberFormatException(token);
        }
        return value;
    }
}
