package dev.skinforge.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Friends are shared between all servers. Maps UUID to the last known name. */
public class FriendList {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private Map<String, String> friends = new LinkedHashMap<>();

    public boolean contains(UUID uuid, String name) {
        if (friends.isEmpty()) {
            return false;
        }
        if (uuid != null && friends.containsKey(uuid.toString())) {
            return true;
        }
        if (name != null) {
            for (String friend : friends.values()) {
                if (name.equalsIgnoreCase(friend)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** @return true when the player is a friend after the call */
    public boolean toggle(UUID uuid, String name) {
        if (contains(uuid, name)) {
            friends.remove(uuid.toString());
            friends.values().removeIf(friend -> friend.equalsIgnoreCase(name));
            return false;
        }
        friends.put(uuid.toString(), name);
        return true;
    }

    public String toJson() {
        return GSON.toJson(this);
    }

    public static FriendList fromJson(String json) {
        FriendList list = GSON.fromJson(json, FriendList.class);
        if (list == null) {
            throw new JsonParseException("Empty friend list");
        }
        if (list.friends == null) {
            list.friends = new LinkedHashMap<>();
        }
        list.friends.values().removeIf(name -> name == null);
        return list;
    }
}
