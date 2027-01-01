package dev.skinforge;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.api.ClientModInitializer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class ModMetadataTest {
    private static String read(String resource) throws IOException {
        try (InputStream stream = ModMetadataTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(stream, resource + " is missing");
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static JsonObject json(String resource) throws IOException {
        return JsonParser.parseString(read(resource)).getAsJsonObject();
    }

    @Test
    void modJsonPointsToRealThings() throws Exception {
        // Read from the source folder: the class path holds one fabric.mod.json per Fabric API module.
        JsonObject mod = JsonParser.parseString(Files.readString(Path.of("src/main/resources/fabric.mod.json"))).getAsJsonObject();
        assertEquals("skinforge", mod.get("id").getAsString());
        assertEquals("client", mod.get("environment").getAsString());
        for (JsonElement entry : mod.getAsJsonObject("entrypoints").getAsJsonArray("client")) {
            Class<?> type = Class.forName(entry.getAsString(), false, getClass().getClassLoader());
            assertTrue(ClientModInitializer.class.isAssignableFrom(type));
        }
        for (JsonElement mixins : mod.getAsJsonArray("mixins")) {
            read(mixins.getAsJsonObject().get("config").getAsString());
        }
        read(mod.get("icon").getAsString());
    }

    @Test
    void mixinConfigListsExactlyTheMixinsInThePackage() throws Exception {
        JsonObject config = json("skinforge.mixins.json");
        Set<String> listed = new TreeSet<>();
        config.getAsJsonArray("client").forEach(name -> listed.add(name.getAsString()));
        Path folder = Path.of("src/main/java", config.get("package").getAsString().split("\\."));
        try (Stream<Path> files = Files.list(folder)) {
            Set<String> present = files.map(file -> file.getFileName().toString().replace(".java", "")).collect(Collectors.toCollection(TreeSet::new));
            assertEquals(present, listed);
        }
    }

    /** Loading the class applies the mixins. With defaultRequire = 1 a wrong target fails right here. */
    @ParameterizedTest
    @CsvSource({
        "net.minecraft.client.network.AbstractClientPlayerEntity, replaceSkin",
        "net.minecraft.client.render.entity.PlayerEntityRenderer, attachAppearance",
        "net.minecraft.client.render.entity.PlayerEntityRenderer, scale",
        "net.minecraft.client.render.entity.PlayerEntityRenderer, renderArm",
        "net.minecraft.client.render.entity.LivingEntityRenderer, renderCustomModel",
        "net.minecraft.client.render.entity.LivingEntityRenderer, hideVanillaBody"
    })
    void mixinsApplyToTheGame(String target, String handler) throws Exception {
        Class<?> type = Class.forName(target, false, getClass().getClassLoader());
        assertTrue(Arrays.stream(type.getDeclaredMethods()).map(Method::getName).anyMatch(name -> name.endsWith("skinforge$" + handler)),
            handler + " was not merged into " + target);
    }

    @Test
    void everyTextIsTranslated() throws Exception {
        JsonObject english = json("assets/skinforge/lang/en_us.json");
        JsonObject russian = json("assets/skinforge/lang/ru_ru.json");
        assertEquals(english.keySet(), russian.keySet());
        for (String key : english.keySet()) {
            assertEquals(placeholders(english, key), placeholders(russian, key), key);
        }
        Pattern literal = Pattern.compile("\"((?:key\\.)?skinforge\\.[a-z0-9_.]+[a-z0-9])\"");
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                Matcher matcher = literal.matcher(Files.readString(file));
                while (matcher.find()) {
                    assertTrue(english.has(matcher.group(1)), matcher.group(1) + " used in " + file.getFileName());
                }
            }
        }
    }

    private static long placeholders(JsonObject lang, String key) {
        return Pattern.compile("%s").matcher(lang.get(key).getAsString()).results().count();
    }
}
