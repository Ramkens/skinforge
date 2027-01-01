package dev.skinforge.model;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import dev.skinforge.SkinForgeException;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reads Blockbench projects (.bbmodel), both the classic layout and the one from Blockbench 5
 * where group data lives in a separate "groups" array.
 *
 * <p>Blockbench uses Y up with feet at 0. Vanilla models use Y down with feet at 24, and X mirrored,
 * which together is a half turn around Z: (x, y, z) becomes (-x, 24 - y, z).
 */
public final class BbModelParser {
    private static final int MAX_DEPTH = 64;
    private static final String[] FACES = {"north", "south", "east", "west", "up", "down"};

    private final JsonObject root;
    private final Map<String, JsonObject> elements = new HashMap<>();
    private final Map<String, JsonObject> groups = new HashMap<>();
    private final Set<String> usedElements = new HashSet<>();
    private final List<float[]> textureSizes = new ArrayList<>();
    private float resolutionX = 64.0F;
    private float resolutionY = 64.0F;
    private float offsetX;
    private float offsetZ;
    private boolean projectBoxUv;
    private boolean ignoreNullTextures;

    private BbModelParser(JsonObject root) {
        this.root = root;
    }

    public static CustomPlayerModel parse(String json) throws SkinForgeException {
        try {
            JsonElement element = JsonParser.parseString(json);
            if (!element.isJsonObject()) {
                throw new SkinForgeException("skinforge.error.bbmodel_invalid");
            }
            return new BbModelParser(element.getAsJsonObject()).parse();
        } catch (JsonParseException | IllegalStateException | IllegalArgumentException | ClassCastException
                 | UnsupportedOperationException | IndexOutOfBoundsException | StackOverflowError e) {
            throw new SkinForgeException(e, "skinforge.error.bbmodel_invalid");
        }
    }

    private CustomPlayerModel parse() throws SkinForgeException {
        if (!root.has("elements") || !root.has("outliner")) {
            throw new SkinForgeException("skinforge.error.bbmodel_invalid");
        }
        JsonObject resolution = object(root, "resolution");
        if (resolution != null) {
            resolutionX = positive(number(resolution, "width", 64.0F), 64.0F);
            resolutionY = positive(number(resolution, "height", 64.0F), 64.0F);
        }
        JsonObject meta = object(root, "meta");
        if (meta != null) {
            projectBoxUv = bool(meta, "box_uv", false);
            if ("java_block".equals(string(meta, "model_format", ""))) {
                // Block models are centred on 8,8 instead of 0,0.
                offsetX = -8.0F;
                offsetZ = -8.0F;
            }
        }

        List<CustomPlayerModel.EmbeddedTexture> textures = readTextures();
        for (JsonElement entry : root.getAsJsonArray("elements")) {
            JsonObject element = entry.getAsJsonObject();
            elements.put(string(element, "uuid", "#" + elements.size()), element);
        }
        ignoreNullTextures = elements.values().stream().noneMatch(BbModelParser::hasTexturedFace);
        if (root.has("groups") && root.get("groups").isJsonArray()) {
            for (JsonElement entry : root.getAsJsonArray("groups")) {
                JsonObject group = entry.getAsJsonObject();
                groups.put(string(group, "uuid", ""), group);
            }
        }

        List<Bone> tree = new ArrayList<>();
        Bone loose = new Bone("skinforge_root");
        loose.pivotY = 24.0F;
        for (JsonElement node : root.getAsJsonArray("outliner")) {
            readNode(node, loose, tree, 0);
        }
        if (!loose.quads().isEmpty()) {
            tree.add(loose);
        }
        return CustomPlayerModel.build(tree, textures);
    }

    private static boolean hasTexturedFace(JsonObject element) {
        JsonObject faces = object(element, "faces");
        return faces != null && faces.entrySet().stream().anyMatch(face ->
            face.getValue().isJsonObject()
                && !(face.getValue().getAsJsonObject().has("texture") && face.getValue().getAsJsonObject().get("texture").isJsonNull()));
    }

    private List<CustomPlayerModel.EmbeddedTexture> readTextures() {
        List<CustomPlayerModel.EmbeddedTexture> textures = new ArrayList<>();
        if (!root.has("textures") || !root.get("textures").isJsonArray()) {
            return textures;
        }
        for (JsonElement entry : root.getAsJsonArray("textures")) {
            JsonObject texture = entry.getAsJsonObject();
            byte[] png = null;
            String source = string(texture, "source", "");
            int comma = source.indexOf(',');
            if (source.startsWith("data:image/png") && comma > 0) {
                png = Base64.getMimeDecoder().decode(source.substring(comma + 1));
            }
            textures.add(new CustomPlayerModel.EmbeddedTexture(string(texture, "name", "texture"), png));
            textureSizes.add(new float[]{
                positive(number(texture, "uv_width", 0.0F), resolutionX),
                positive(number(texture, "uv_height", 0.0F), resolutionY)
            });
        }
        return textures;
    }

    private void readNode(JsonElement node, Bone parent, List<Bone> siblings, int depth) throws SkinForgeException {
        if (depth > MAX_DEPTH) {
            throw new SkinForgeException("skinforge.error.bbmodel_invalid");
        }
        if (node.isJsonPrimitive()) {
            String uuid = node.getAsString();
            JsonObject element = elements.get(uuid);
            if (element != null && usedElements.add(uuid)) {
                readElement(element, parent);
            }
            return;
        }

        JsonObject outline = node.getAsJsonObject();
        JsonObject data = groups.getOrDefault(string(outline, "uuid", ""), outline);
        if (!bool(data, "visibility", true) || !bool(data, "export", true)) {
            return;
        }
        Bone bone = new Bone(string(data, "name", "bone"));
        float[] origin = vector(data, "origin", 0.0F);
        float[] rotation = vector(data, "rotation", 0.0F);
        bone.pivotX = -(origin[0] + (data.has("origin") ? offsetX : 0.0F));
        bone.pivotY = 24.0F - origin[1];
        bone.pivotZ = origin[2] + (data.has("origin") ? offsetZ : 0.0F);
        bone.pitch = (float) Math.toRadians(-rotation[0]);
        bone.yaw = (float) Math.toRadians(-rotation[1]);
        bone.roll = (float) Math.toRadians(rotation[2]);

        if (outline.has("children") && outline.get("children").isJsonArray()) {
            for (JsonElement child : outline.getAsJsonArray("children")) {
                readNode(child, bone, bone.children, depth + 1);
            }
        }
        siblings.add(bone);
    }

    private void readElement(JsonObject element, Bone bone) {
        if (!bool(element, "visibility", true) || !bool(element, "export", true)) {
            return;
        }
        switch (string(element, "type", "cube")) {
            case "cube" -> readCube(element, bone);
            case "mesh" -> readMesh(element, bone);
            default -> {
                // Locators, null objects and cameras have nothing to draw.
            }
        }
    }

    private Matrix4f elementMatrix(JsonObject element, boolean translateToOrigin) {
        float[] origin = vector(element, "origin", 0.0F);
        float[] rotation = vector(element, "rotation", 0.0F);
        Matrix4f matrix = new Matrix4f()
            .translate(origin[0], origin[1], origin[2])
            .rotateZYX((float) Math.toRadians(rotation[2]), (float) Math.toRadians(rotation[1]), (float) Math.toRadians(rotation[0]));
        return translateToOrigin ? matrix : matrix.translate(-origin[0], -origin[1], -origin[2]);
    }

    private void readCube(JsonObject element, Bone bone) {
        JsonObject faces = object(element, "faces");
        boolean boxUv = bool(element, "box_uv", projectBoxUv);
        if (faces == null && !boxUv) {
            return;
        }
        float[] from = vector(element, "from", 0.0F);
        float[] to = vector(element, "to", 0.0F);
        float inflate = number(element, "inflate", 0.0F);
        float[] size = {to[0] - from[0], to[1] - from[1], to[2] - from[2]};
        float[] min = {from[0] - inflate, from[1] - inflate, from[2] - inflate};
        float[] max = {to[0] + inflate, to[1] + inflate, to[2] + inflate};
        Matrix4f matrix = elementMatrix(element, false);

        for (String name : FACES) {
            JsonObject face = faces == null ? null : object(faces, name);
            if (faces != null && face == null || face != null && isDisabled(face)) {
                continue;
            }
            float[] uv = face != null && face.has("uv") ? vector(face, "uv", 4, 0.0F)
                : boxUv ? boxUv(element, name, size) : null;
            if (uv == null) {
                continue;
            }
            int texture = textureIndex(face);
            addFace(bone, matrix, corners(name, min, max), rotateUv(uv, face == null ? 0 : (int) number(face, "rotation", 0.0F)), texture);
        }
    }

    /** Corners seen from outside: top left, top right, bottom left, bottom right. */
    private static float[][] corners(String face, float[] a, float[] b) {
        return switch (face) {
            case "north" -> new float[][]{{b[0], b[1], a[2]}, {a[0], b[1], a[2]}, {b[0], a[1], a[2]}, {a[0], a[1], a[2]}};
            case "south" -> new float[][]{{a[0], b[1], b[2]}, {b[0], b[1], b[2]}, {a[0], a[1], b[2]}, {b[0], a[1], b[2]}};
            case "east" -> new float[][]{{b[0], b[1], b[2]}, {b[0], b[1], a[2]}, {b[0], a[1], b[2]}, {b[0], a[1], a[2]}};
            case "west" -> new float[][]{{a[0], b[1], a[2]}, {a[0], b[1], b[2]}, {a[0], a[1], a[2]}, {a[0], a[1], b[2]}};
            case "up" -> new float[][]{{a[0], b[1], a[2]}, {b[0], b[1], a[2]}, {a[0], b[1], b[2]}, {b[0], b[1], b[2]}};
            default -> new float[][]{{a[0], a[1], b[2]}, {b[0], a[1], b[2]}, {a[0], a[1], a[2]}, {b[0], a[1], a[2]}};
        };
    }

    /** UV per corner in the same order as {@link #corners}, turned clockwise in 90 degree steps. */
    private static float[][] rotateUv(float[] uv, int rotation) {
        float[][] corners = {{uv[0], uv[1]}, {uv[2], uv[1]}, {uv[0], uv[3]}, {uv[2], uv[3]}};
        for (int turns = Math.floorMod(rotation, 360) / 90; turns > 0; turns--) {
            float[] first = corners[0];
            corners[0] = corners[2];
            corners[2] = corners[3];
            corners[3] = corners[1];
            corners[1] = first;
        }
        return corners;
    }

    private static float[] boxUv(JsonObject element, String face, float[] size) {
        float[] offset = vector(element, "uv_offset", 2, 0.0F);
        boolean mirror = bool(element, "mirror_uv", false);
        float x = (float) Math.floor(size[0]);
        float y = (float) Math.floor(size[1]);
        float z = (float) Math.floor(size[2]);
        String source = face;
        if (mirror && face.equals("east")) {
            source = "west";
        } else if (mirror && face.equals("west")) {
            source = "east";
        }
        float[] box = switch (source) {
            case "east" -> new float[]{0, z, z, z + y};
            case "west" -> new float[]{z + x, z, z + x + z, z + y};
            case "up" -> new float[]{z + x, z, z, 0};
            case "down" -> new float[]{z + x + x, 0, z + x, z};
            case "south" -> new float[]{z + x + z, z, z + x + z + x, z + y};
            default -> new float[]{z, z, z + x, z + y};
        };
        if (mirror) {
            float swap = box[0];
            box[0] = box[2];
            box[2] = swap;
        }
        return new float[]{box[0] + offset[0], box[1] + offset[1], box[2] + offset[0], box[3] + offset[1]};
    }

    private void readMesh(JsonObject element, Bone bone) {
        JsonObject vertexMap = object(element, "vertices");
        JsonObject faces = object(element, "faces");
        if (vertexMap == null || faces == null) {
            return;
        }
        Matrix4f matrix = elementMatrix(element, true);
        for (Map.Entry<String, JsonElement> entry : faces.entrySet()) {
            JsonObject face = entry.getValue().getAsJsonObject();
            if (isDisabled(face) || !face.has("vertices")) {
                continue;
            }
            JsonObject uvMap = object(face, "uv");
            List<float[]> points = new ArrayList<>();
            List<float[]> uvs = new ArrayList<>();
            for (JsonElement id : face.getAsJsonArray("vertices")) {
                String key = id.getAsString();
                if (vertexMap.has(key)) {
                    points.add(vector(vertexMap, key, 0.0F));
                    uvs.add(uvMap != null && uvMap.has(key) ? vector(uvMap, key, 2, 0.0F) : new float[2]);
                }
            }
            // Corner order is TL, TR, BL, BR and faces are emitted TR, TL, BL, BR.
            if (points.size() == 4) {
                sortQuad(points, uvs);
                addFace(bone, matrix,
                    new float[][]{points.get(1), points.get(0), points.get(2), points.get(3)},
                    new float[][]{uvs.get(1), uvs.get(0), uvs.get(2), uvs.get(3)}, textureIndex(face));
            } else if (points.size() == 3) {
                addFace(bone, matrix,
                    new float[][]{points.get(1), points.get(0), points.get(2), points.get(2)},
                    new float[][]{uvs.get(1), uvs.get(0), uvs.get(2), uvs.get(2)}, textureIndex(face));
            }
        }
    }

    /** Blockbench does not store quad corners in drawing order, so walk them around the centre. */
    private static void sortQuad(List<float[]> points, List<float[]> uvs) {
        Vector3f center = new Vector3f();
        points.forEach(point -> center.add(point[0] / 4.0F, point[1] / 4.0F, point[2] / 4.0F));
        Vector3f axisX = new Vector3f(points.get(0)).sub(center);
        Vector3f normal = new Vector3f();
        for (int i = 1; i < 4 && normal.lengthSquared() < 1.0E-8F; i++) {
            normal.set(axisX).cross(new Vector3f(points.get(i)).sub(center));
        }
        if (normal.lengthSquared() < 1.0E-8F) {
            return;
        }
        Vector3f axisY = new Vector3f(normal).cross(axisX);
        // Both axes need equal length for the angle to be right.
        axisX.normalize();
        axisY.normalize();
        List<Integer> order = new ArrayList<>(List.of(0, 1, 2, 3));
        order.sort(Comparator.comparingDouble(index -> {
            Vector3f offset = new Vector3f(points.get(index)).sub(center);
            return Math.atan2(offset.dot(axisY), offset.dot(axisX));
        }));
        List<float[]> sortedPoints = order.stream().map(points::get).toList();
        List<float[]> sortedUvs = order.stream().map(uvs::get).toList();
        for (int i = 0; i < 4; i++) {
            points.set(i, sortedPoints.get(i));
            uvs.set(i, sortedUvs.get(i));
        }
    }

    private void addFace(Bone bone, Matrix4f matrix, float[][] corners, float[][] cornerUvs, int texture) {
        // Same winding as vanilla cuboids: top right, top left, bottom left, bottom right.
        int[] order = {1, 0, 2, 3};
        float[] textureSize = texture < textureSizes.size() ? textureSizes.get(texture) : new float[]{resolutionX, resolutionY};
        float[] positions = new float[12];
        float[] uvs = new float[8];
        Vector3f[] points = new Vector3f[4];
        for (int i = 0; i < 4; i++) {
            Vector3f point = matrix.transformPosition(new Vector3f(corners[order[i]]));
            point.set(-(point.x + offsetX), 24.0F - point.y, point.z + offsetZ);
            points[i] = point;
            positions[i * 3] = point.x;
            positions[i * 3 + 1] = point.y;
            positions[i * 3 + 2] = point.z;
            uvs[i * 2] = cornerUvs[order[i]][0] / textureSize[0];
            uvs[i * 2 + 1] = cornerUvs[order[i]][1] / textureSize[1];
        }
        Vector3f normal = QuadMath.normal(points[0], points[1], points[2], points[3]);
        if (normal != null) {
            bone.addQuad(new Quad(positions, uvs, normal.x, normal.y, normal.z, texture));
        }
    }

    private boolean isDisabled(JsonObject face) {
        return !ignoreNullTextures && face.has("texture") && face.get("texture").isJsonNull();
    }

    private int textureIndex(JsonObject face) {
        if (face != null && face.has("texture") && face.get("texture").isJsonPrimitive()) {
            var primitive = face.getAsJsonPrimitive("texture");
            if (primitive.isNumber()) {
                int index = primitive.getAsInt();
                return index >= 0 && index < Math.max(1, textureSizes.size()) ? index : 0;
            }
        }
        return 0;
    }

    private static JsonObject object(JsonObject parent, String key) {
        return parent.has(key) && parent.get(key).isJsonObject() ? parent.getAsJsonObject(key) : null;
    }

    private static String string(JsonObject parent, String key, String fallback) {
        return parent.has(key) && parent.get(key).isJsonPrimitive() ? parent.get(key).getAsString() : fallback;
    }

    private static boolean bool(JsonObject parent, String key, boolean fallback) {
        return parent.has(key) && parent.get(key).isJsonPrimitive() && parent.getAsJsonPrimitive(key).isBoolean()
            ? parent.get(key).getAsBoolean() : fallback;
    }

    private static float number(JsonObject parent, String key, float fallback) {
        if (!parent.has(key) || !parent.get(key).isJsonPrimitive()) {
            return fallback;
        }
        return finite(parent.get(key).getAsFloat());
    }

    private static float[] vector(JsonObject parent, String key, float fallback) {
        return vector(parent, key, 3, fallback);
    }

    private static float[] vector(JsonObject parent, String key, int length, float fallback) {
        float[] result = new float[length];
        JsonArray array = parent.has(key) && parent.get(key).isJsonArray() ? parent.getAsJsonArray(key) : null;
        for (int i = 0; i < length; i++) {
            result[i] = array != null && i < array.size() ? finite(array.get(i).getAsFloat()) : fallback;
        }
        return result;
    }

    private static float finite(float value) {
        if (!Float.isFinite(value)) {
            throw new IllegalArgumentException("Number out of range");
        }
        return value;
    }

    private static float positive(float value, float fallback) {
        return value > 0.0F ? value : fallback;
    }
}
