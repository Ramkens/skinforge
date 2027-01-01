package dev.skinforge.model;

import java.util.Locale;

/** Builds small .bbmodel projects. Coordinates are Blockbench coordinates (Y up, feet at 0). */
final class TestModels {
    static final String PIXEL_PNG =
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==";

    private TestModels() {
    }

    static String cube(String id, double[] from, double[] to, int u, int v, String extra) {
        return String.format(Locale.ROOT,
            "{\"uuid\":\"%s\",\"type\":\"cube\",\"box_uv\":true,\"uv_offset\":[%d,%d],\"from\":[%s,%s,%s],\"to\":[%s,%s,%s],\"origin\":[0,0,0]%s}",
            id, u, v, from[0], from[1], from[2], to[0], to[1], to[2], extra);
    }

    static String project(String elements, String outliner) {
        return "{\"meta\":{\"format_version\":\"4.10\",\"model_format\":\"modded_entity\",\"box_uv\":true},"
            + "\"resolution\":{\"width\":64,\"height\":64},\"elements\":[" + elements + "],\"outliner\":[" + outliner + "],"
            + "\"textures\":[{\"name\":\"skin.png\",\"source\":\"data:image/png;base64," + PIXEL_PNG + "\"}]}";
    }

    static String group(String name, String origin, String rotation, String children) {
        return "{\"name\":\"" + name + "\",\"uuid\":\"g_" + name + "\",\"origin\":" + origin + ",\"rotation\":" + rotation + ",\"children\":[" + children + "]}";
    }

    /** The vanilla wide player, rebuilt by hand as Blockbench shows it: the right arm is at +X. */
    static String steve() {
        String elements = String.join(",",
            cube("head", new double[]{-4, 24, -4}, new double[]{4, 32, 4}, 0, 0, ""),
            cube("body", new double[]{-4, 12, -2}, new double[]{4, 24, 2}, 16, 16, ""),
            cube("rarm", new double[]{4, 12, -2}, new double[]{8, 24, 2}, 40, 16, ""),
            cube("larm", new double[]{-8, 12, -2}, new double[]{-4, 24, 2}, 32, 48, ""),
            cube("rleg", new double[]{-0.1, 0, -2}, new double[]{3.9, 12, 2}, 0, 16, ""),
            cube("lleg", new double[]{-3.9, 0, -2}, new double[]{0.1, 12, 2}, 16, 48, ""));
        String none = "[0,0,0]";
        String outliner = group("player", none, none, String.join(",",
            group("Head", "[0,24,0]", none, "\"head\""),
            group("Body", "[0,24,0]", none, "\"body\"," + group("Right Arm", "[5,22,0]", none, "\"rarm\"") + "," + group("left_arm", "[-5,22,0]", none, "\"larm\"")),
            group("RightLeg", "[1.9,12,0]", none, "\"rleg\""),
            group("leg_left", "[-1.9,12,0]", none, "\"lleg\"")));
        return project(elements, outliner);
    }
}
