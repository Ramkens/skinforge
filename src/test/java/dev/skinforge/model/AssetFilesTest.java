package dev.skinforge.model;

import dev.skinforge.SkinForgeException;
import dev.skinforge.net.AssetDownloader;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

class AssetFilesTest {
    private static byte[] text(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void recognisesContent() {
        assertEquals(AssetType.PNG, AssetFiles.sniff(Base64.getDecoder().decode(TestModels.PIXEL_PNG)));
        assertEquals(AssetType.BBMODEL, AssetFiles.sniff(text(TestModels.steve())));
        assertEquals(AssetType.OBJ, AssetFiles.sniff(text("# x\nv 0 1.0 2\n")));
        assertNull(AssetFiles.sniff(text("<html>v 1 2 3</html>")));
        assertNull(AssetFiles.sniff(text("{\"a\":1}")));
        assertNull(AssetFiles.sniff(new byte[0]));
    }

    @Test
    void checksImagesBeforeDecoding() throws Exception {
        byte[] png = Base64.getDecoder().decode(TestModels.PIXEL_PNG);
        assertArrayEquals(new int[]{1, 1}, AssetFiles.pngSize(png));
        png[16] = 0x7F;
        assertThrows(SkinForgeException.class, () -> AssetFiles.pngSize(png));
        AssetFiles.checkSkinSize(64, 64);
        AssetFiles.checkSkinSize(64, 32);
        AssetFiles.checkSkinSize(512, 512);
        assertThrows(SkinForgeException.class, () -> AssetFiles.checkSkinSize(100, 100));
        assertThrows(SkinForgeException.class, () -> AssetFiles.checkSkinSize(64, 128));
    }

    @Test
    void cleansFileNames() {
        assertEquals("evil.png", AssetFiles.cleanName("../../evil.png", AssetType.PNG));
        assertEquals("evil.obj", AssetFiles.cleanName("C:\\temp\\evil.png", AssetType.OBJ));
        assertEquals("Лиса 2.bbmodel", AssetFiles.cleanName("Лиса 2.BBMODEL", AssetType.BBMODEL));
        assertEquals("import.png", AssetFiles.cleanName("", AssetType.PNG));
        assertEquals("import.png", AssetFiles.cleanName("..", AssetType.PNG));
        assertEquals("_con.png", AssetFiles.cleanName("con.png", AssetType.PNG));
        assertEquals("a_b.png", AssetFiles.cleanName("a?b", AssetType.PNG));
    }

    @Test
    void acceptsOnlyWebLinks() throws Exception {
        assertEquals("example.com", AssetDownloader.parseUrl(" https://example.com/my skin.png ").getHost());
        assertThrows(SkinForgeException.class, () -> AssetDownloader.parseUrl("file:///etc/passwd"));
        assertThrows(SkinForgeException.class, () -> AssetDownloader.parseUrl("https://"));
        assertThrows(SkinForgeException.class, () -> AssetDownloader.parseUrl("https://exa mple"));
    }
}
