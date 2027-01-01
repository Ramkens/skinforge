package dev.skinforge.config;

import java.util.Locale;
import java.util.regex.Pattern;

/** Turns a server address into a file name that is safe on every OS. */
public final class ServerKeys {
    public static final String SINGLEPLAYER = "singleplayer";
    private static final Pattern RESERVED = Pattern.compile("(con|prn|aux|nul|com\\d|lpt\\d)(\\..*)?");

    private ServerKeys() {
    }

    public static String fromAddress(String address) {
        if (address == null || address.isBlank()) {
            return "unknown_server";
        }
        String key = address.trim().toLowerCase(Locale.ROOT);
        if (key.endsWith(":25565")) {
            key = key.substring(0, key.length() - ":25565".length());
        }
        key = key.replaceAll("[^a-z0-9._-]", "_").replaceAll("^\\.+|\\.+$", "");
        if (key.length() > 120) {
            key = key.substring(0, 100) + "_" + Integer.toHexString(key.hashCode());
        }
        if (key.isEmpty()) {
            return "unknown_server";
        }
        if (key.equals(SINGLEPLAYER) || RESERVED.matcher(key).matches()) {
            key = "_" + key;
        }
        return key;
    }
}
