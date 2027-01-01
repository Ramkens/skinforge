package dev.skinforge.config;

import com.google.gson.JsonParseException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ServerConfigTest {
    private static final UUID ALEX = UUID.fromString("00000000-0000-0000-0000-00000000000a");

    @Test
    void survivesARoundTrip() {
        ServerConfig config = new ServerConfig();
        config.hideArmor = false;
        config.global.enabled = true;
        config.global.exceptSelf = true;
        config.global.exceptFriends = true;
        config.global.assignment = new Assignment("лиса.bbmodel");
        config.global.assignment.scale = 1.5F;
        Assignment personal = config.setPlayer(ALEX, "Alex", "knight.png");
        personal.yOffset = -0.5F;
        personal.glow = 0.75F;

        ServerConfig copy = ServerConfig.fromJson(config.toJson());

        assertFalse(copy.hideArmor);
        assertTrue(copy.global.enabled && copy.global.exceptSelf && copy.global.exceptFriends);
        assertEquals("лиса.bbmodel", copy.global.assignment.asset);
        assertEquals(1.5F, copy.global.assignment.scale);
        assertEquals("knight.png", copy.findPlayer(ALEX, null).asset);
        assertEquals(-0.5F, copy.findPlayer(ALEX, null).yOffset);
        assertEquals(0.75F, copy.findPlayer(ALEX, null).glow);
        assertEquals(config.toJson(), copy.toJson());
    }

    @Test
    void repairsMissingAndOutOfRangeValues() {
        ServerConfig config = ServerConfig.fromJson("""
            {"global": {"enabled": true, "assignment": {"asset": " ", "scale": 999, "yOffset": -50, "glow": 7}},
             "players": {"x": null, "y": {"name": "Y"}, "z": {"name": "Z", "assignment": {"asset": "a.png", "scale": 0}}}}""");
        assertFalse(config.global.assignment.hasAsset());
        assertEquals(Assignment.MAX_SCALE, config.global.assignment.scale);
        assertEquals(Assignment.MIN_Y_OFFSET, config.global.assignment.yOffset);
        assertEquals(1.0F, config.global.assignment.glow);
        assertEquals(1, config.playerCount());
        assertEquals(Assignment.MIN_SCALE, config.findPlayer(null, "z").scale);
        assertNotNull(ServerConfig.fromJson("{}").global.assignment);
    }

    @Test
    void rejectsBrokenJson() {
        assertThrows(JsonParseException.class, () -> ServerConfig.fromJson("{ broken"));
        assertThrows(JsonParseException.class, () -> ServerConfig.fromJson(""));
    }

    @Test
    void reassigningKeepsDisplaySettingsAndOneEntry() {
        ServerConfig config = new ServerConfig();
        config.setPlayer(ALEX, "Alex", "a.png").scale = 2.0F;
        // The same name with another UUID, as seen behind some proxies.
        Assignment again = config.setPlayer(UUID.randomUUID(), "alex", "b.png");
        assertEquals(2.0F, again.scale);
        assertEquals(1, config.playerCount());
        assertTrue(config.removePlayer(null, "ALEX"));
        assertEquals(0, config.playerCount());
    }

    @Test
    void forgetsDeletedAssets() {
        ServerConfig config = new ServerConfig();
        config.setPlayer(ALEX, "Alex", "a.png");
        config.global.enabled = true;
        config.global.assignment.asset = "a.png";
        config.forgetAsset("a.png");
        assertNull(config.findPlayer(ALEX, "Alex"));
        assertFalse(config.global.enabled);
    }

    @Test
    void makesSafeFileNames() {
        assertEquals("play.example.com", ServerKeys.fromAddress("Play.Example.com:25565"));
        assertEquals("10.0.0.1_25570", ServerKeys.fromAddress("10.0.0.1:25570"));
        assertEquals("_.._etc_passwd", ServerKeys.fromAddress("../../etc/passwd"));
        assertEquals("_con", ServerKeys.fromAddress("con"));
        assertEquals("_singleplayer", ServerKeys.fromAddress("singleplayer"));
        assertEquals("unknown_server", ServerKeys.fromAddress(null));
        assertEquals("___1_", ServerKeys.fromAddress("[::1]"));
    }

    @Test
    void managerSavesPerServerAndRecoversFromBrokenFiles(@TempDir Path root) throws Exception {
        ConfigManager manager = new ConfigManager(root);
        manager.finishLoading("one", manager.enterScope("one").get());
        manager.server().setPlayer(ALEX, "Alex", "a.png");
        manager.markServerDirty();
        manager.finishLoading("two", manager.enterScope("two").get());
        assertEquals(0, manager.server().playerCount());
        assertEquals(1, manager.enterScope("one").get().playerCount());

        Files.writeString(manager.serverFile("three"), "not json");
        assertEquals(0, manager.enterScope("three").get().playerCount());
        assertTrue(Files.exists(root.resolve("servers/three.json.bak")));

        manager.friends().toggle(ALEX, "Alex");
        manager.markFriendsDirty();
        manager.close();
        assertTrue(FriendList.fromJson(Files.readString(manager.friendsFile())).contains(ALEX, null));
    }
}
