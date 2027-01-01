package dev.skinforge.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** All overrides for one server (or for singleplayer). */
public class ServerConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    public int version = 1;
    public GlobalOverride global = new GlobalOverride();
    /** Hide vanilla armour and cape on players that use a custom 3D model. */
    public boolean hideArmor = true;
    /** Keyed by player UUID. The name is kept as a fallback for servers that hand out unstable UUIDs. */
    private Map<String, PlayerOverride> players = new LinkedHashMap<>();

    private transient Map<String, PlayerOverride> byName;

    public static class GlobalOverride {
        public boolean enabled = false;
        public boolean exceptSelf = false;
        public boolean exceptFriends = false;
        public Assignment assignment = new Assignment();
    }

    public static class PlayerOverride {
        public String name;
        public Assignment assignment;

        public PlayerOverride() {
        }

        public PlayerOverride(String name, Assignment assignment) {
            this.name = name;
            this.assignment = assignment;
        }
    }

    /** Finds a per-player override by UUID first, then by name (case-insensitive). */
    public Assignment findPlayer(UUID uuid, String name) {
        PlayerOverride override = find(uuid, name);
        return override == null ? null : override.assignment;
    }

    private PlayerOverride find(UUID uuid, String name) {
        if (players.isEmpty()) {
            return null;
        }
        PlayerOverride override = uuid == null ? null : players.get(uuid.toString());
        if (override == null && name != null) {
            override = nameIndex().get(name.toLowerCase(Locale.ROOT));
        }
        return override;
    }

    /** Assigns an asset, keeping display settings the player already had. */
    public Assignment setPlayer(UUID uuid, String name, String asset) {
        PlayerOverride previous = find(uuid, name);
        Assignment assignment = previous == null ? new Assignment() : previous.assignment;
        assignment.asset = asset;
        removePlayer(uuid, name);
        players.put(uuid.toString(), new PlayerOverride(name, assignment));
        byName = null;
        return assignment;
    }

    public boolean removePlayer(UUID uuid, String name) {
        boolean removed = uuid != null && players.remove(uuid.toString()) != null;
        if (name != null) {
            removed |= players.values().removeIf(entry -> name.equalsIgnoreCase(entry.name));
        }
        byName = null;
        return removed;
    }

    /** Drops every reference to a deleted asset. */
    public void forgetAsset(String asset) {
        players.values().removeIf(entry -> asset.equals(entry.assignment.asset));
        byName = null;
        if (asset.equals(global.assignment.asset)) {
            global.assignment.asset = null;
            global.enabled = false;
        }
    }

    public void resetGlobal() {
        global = new GlobalOverride();
    }

    public int playerCount() {
        return players.size();
    }

    private Map<String, PlayerOverride> nameIndex() {
        if (byName == null) {
            Map<String, PlayerOverride> index = new HashMap<>();
            for (PlayerOverride entry : players.values()) {
                if (entry.name != null) {
                    index.put(entry.name.toLowerCase(Locale.ROOT), entry);
                }
            }
            byName = index;
        }
        return byName;
    }

    public String toJson() {
        return GSON.toJson(this);
    }

    /** @throws JsonParseException when the text is not a valid config */
    public static ServerConfig fromJson(String json) {
        ServerConfig config = GSON.fromJson(json, ServerConfig.class);
        if (config == null) {
            throw new JsonParseException("Empty config");
        }
        config.sanitize();
        return config;
    }

    private void sanitize() {
        if (global == null) {
            global = new GlobalOverride();
        }
        if (global.assignment == null) {
            global.assignment = new Assignment();
        }
        global.assignment.sanitize();
        if (players == null) {
            players = new LinkedHashMap<>();
        }
        players.values().removeIf(entry -> entry == null || entry.assignment == null || !entry.assignment.hasAsset());
        players.values().forEach(entry -> entry.assignment.sanitize());
    }
}
