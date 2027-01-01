package dev.skinforge.config;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static dev.skinforge.config.OverrideResolver.Source.*;
import static org.junit.jupiter.api.Assertions.*;

class OverrideResolverTest {
    private static final UUID ME = UUID.randomUUID();
    private static final UUID FRIEND = UUID.randomUUID();
    private static final UUID STRANGER = UUID.randomUUID();

    private final ServerConfig config = new ServerConfig();
    private final FriendList friends = new FriendList();

    @BeforeEach
    void setUp() {
        friends.toggle(FRIEND, "Friend");
    }

    private OverrideResolver.Result resolve(UUID uuid, String name) {
        return OverrideResolver.resolve(config, friends, uuid, name, ME);
    }

    private void enableGlobal() {
        config.global.enabled = true;
        config.global.assignment.asset = "global.bbmodel";
    }

    @Test
    void nothingSetMeansVanilla() {
        assertEquals(VANILLA, resolve(STRANGER, "Stranger").source());
        assertNull(resolve(STRANGER, "Stranger").assignment());
    }

    @Test
    void globalAppliesToEveryoneOnlyWhenEnabledAndChosen() {
        config.global.enabled = true;
        assertEquals(VANILLA, resolve(STRANGER, "Stranger").source());
        enableGlobal();
        assertEquals(GLOBAL, resolve(STRANGER, "Stranger").source());
        assertEquals(GLOBAL, resolve(ME, "Me").source());
        assertEquals("global.bbmodel", resolve(FRIEND, "Friend").assignment().asset);
        config.global.enabled = false;
        assertEquals(VANILLA, resolve(STRANGER, "Stranger").source());
    }

    @Test
    void exceptionsFallBackToVanilla() {
        enableGlobal();
        config.global.exceptSelf = true;
        assertEquals(VANILLA, resolve(ME, "Me").source());
        assertEquals(GLOBAL, resolve(FRIEND, "Friend").source());
        config.global.exceptFriends = true;
        assertEquals(VANILLA, resolve(FRIEND, "Friend").source());
        assertEquals(VANILLA, resolve(UUID.randomUUID(), "friend").source());
        assertEquals(GLOBAL, resolve(STRANGER, "Stranger").source());
    }

    @Test
    void personalOverrideBeatsGlobalAndExceptions() {
        enableGlobal();
        config.global.exceptSelf = true;
        config.global.exceptFriends = true;
        config.setPlayer(ME, "Me", "me.png");
        config.setPlayer(FRIEND, "Friend", "friend.png");
        config.setPlayer(STRANGER, "Stranger", "stranger.png");
        assertEquals("me.png", resolve(ME, "Me").assignment().asset);
        assertEquals("friend.png", resolve(FRIEND, "Friend").assignment().asset);
        assertEquals(PLAYER, resolve(STRANGER, "Stranger").source());
        config.removePlayer(STRANGER, "Stranger");
        assertEquals(GLOBAL, resolve(STRANGER, "Stranger").source());
    }

    @Test
    void nameIsAFallbackForUnstableUuids() {
        config.setPlayer(STRANGER, "Stranger", "stranger.png");
        assertEquals(PLAYER, resolve(UUID.randomUUID(), "STRANGER").source());
    }
}
