package dev.skinforge.gui;

import net.minecraft.client.MinecraftClient;
import org.jspecify.annotations.Nullable;

import java.util.UUID;

/** What a model is applied to: the whole server (no UUID) or one player. */
public record Target(@Nullable UUID uuid, String name) {
    public static final Target GLOBAL = new Target(null, "");

    public boolean isGlobal() {
        return uuid == null;
    }

    public static @Nullable Target self(MinecraftClient client) {
        return client.player == null ? null : new Target(client.player.getUuid(), client.player.getGameProfile().name());
    }
}
