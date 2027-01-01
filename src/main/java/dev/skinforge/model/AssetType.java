package dev.skinforge.model;

import java.util.Locale;

public enum AssetType {
    PNG(".png"), BBMODEL(".bbmodel"), OBJ(".obj");

    public final String extension;

    AssetType(String extension) {
        this.extension = extension;
    }

    public static AssetType fromName(String fileName) {
        String lower = fileName.toLowerCase(Locale.ROOT);
        for (AssetType type : values()) {
            if (lower.endsWith(type.extension)) {
                return type;
            }
        }
        return null;
    }
}
