package dev.skinforge.config;

import java.util.UUID;

/** Decides which override applies to a player: per-player, then server-wide, then vanilla. */
public final class OverrideResolver {
    public enum Source {
        PLAYER, GLOBAL, VANILLA
    }

    public record Result(Source source, Assignment assignment) {
        public static final Result VANILLA = new Result(Source.VANILLA, null);
    }

    private OverrideResolver() {
    }

    public static Result resolve(ServerConfig config, FriendList friends, UUID uuid, String name, UUID selfUuid) {
        Assignment personal = config.findPlayer(uuid, name);
        if (personal != null && personal.hasAsset()) {
            return new Result(Source.PLAYER, personal);
        }

        ServerConfig.GlobalOverride global = config.global;
        if (global.enabled && global.assignment.hasAsset()) {
            boolean excluded = global.exceptSelf && uuid != null && uuid.equals(selfUuid)
                || global.exceptFriends && friends.contains(uuid, name);
            if (!excluded) {
                return new Result(Source.GLOBAL, global.assignment);
            }
        }
        return Result.VANILLA;
    }
}
