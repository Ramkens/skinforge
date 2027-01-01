package dev.skinforge.model;

import dev.skinforge.SkinForgeException;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;

/** File name and content checks that run before anything is cached. */
public final class AssetFiles {
    public static final int MAX_BYTES = 32 * 1024 * 1024;
    public static final int MAX_TEXTURE_SIZE = 4096;
    /** Suffix of textures that were stored next to a model; they are hidden in the library. */
    public static final String TEXTURE_SUFFIX = ".texture.png";
    private static final byte[] PNG_MAGIC = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};

    private AssetFiles() {
    }

    /** Guesses the format from the first bytes. Returns null for anything unknown, e.g. an HTML page. */
    public static AssetType sniff(byte[] data) {
        if (isPng(data)) {
            return AssetType.PNG;
        }
        String head = new String(data, 0, Math.min(data.length, 64 * 1024), StandardCharsets.UTF_8).stripLeading();
        if (head.startsWith("{")) {
            String all = new String(data, StandardCharsets.UTF_8);
            return all.contains("\"outliner\"") && all.contains("\"elements\"") ? AssetType.BBMODEL : null;
        }
        if (!head.startsWith("<") && head.lines().anyMatch(line -> line.matches("v\\s+-?[\\d.].*"))) {
            return AssetType.OBJ;
        }
        return null;
    }

    public static boolean isPng(byte[] data) {
        return data.length > 24 && Arrays.equals(data, 0, PNG_MAGIC.length, PNG_MAGIC, 0, PNG_MAGIC.length);
    }

    /** Reads {width, height} from the PNG header without decoding, so huge images are refused early. */
    public static int[] pngSize(byte[] data) throws SkinForgeException {
        if (!isPng(data)) {
            throw new SkinForgeException("skinforge.error.png_invalid");
        }
        ByteBuffer header = ByteBuffer.wrap(data, 16, 8);
        int width = header.getInt();
        int height = header.getInt();
        if (width <= 0 || height <= 0) {
            throw new SkinForgeException("skinforge.error.png_invalid");
        }
        if (width > MAX_TEXTURE_SIZE || height > MAX_TEXTURE_SIZE) {
            throw new SkinForgeException("skinforge.error.png_too_large", width, height, MAX_TEXTURE_SIZE);
        }
        return new int[]{width, height};
    }

    /** Skins are 64x64, old 64x32, or a whole multiple of either. */
    public static void checkSkinSize(int width, int height) throws SkinForgeException {
        if (width % 64 != 0 || height != width && height * 2 != width) {
            throw new SkinForgeException("skinforge.error.skin_size", width, height);
        }
    }

    /** Makes a safe file name that always ends with the right extension. */
    public static String cleanName(String name, AssetType type) {
        String base = name == null ? "" : name;
        base = base.substring(Math.max(base.lastIndexOf('/'), base.lastIndexOf('\\')) + 1);
        AssetType current = AssetType.fromName(base);
        if (current != null) {
            base = base.substring(0, base.length() - current.extension.length());
        }
        base = base.replaceAll("[\\p{Cntrl}<>:\"|?*]", "_").strip().replaceAll("^\\.+|[. ]+$", "");
        if (base.toLowerCase(Locale.ROOT).endsWith(".texture")) {
            base = base.substring(0, base.length() - ".texture".length());
        }
        if (base.length() > 80) {
            base = base.substring(0, 80).strip();
        }
        if (base.isEmpty()) {
            base = "import";
        }
        if (base.matches("(?i)(con|prn|aux|nul|com\\d|lpt\\d)(\\..*)?")) {
            base = "_" + base;
        }
        return base + type.extension;
    }
}
