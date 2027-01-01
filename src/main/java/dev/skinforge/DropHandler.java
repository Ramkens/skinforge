package dev.skinforge;

import dev.skinforge.gui.SkinForgeScreen;
import dev.skinforge.model.AssetType;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.pack.PackScreen;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWDropCallback;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Receives files dropped on the window. Anything that is not ours goes to the vanilla callback. */
final class DropHandler {
    private static final Logger LOGGER = LoggerFactory.getLogger("SkinForge/Drop");

    private final MinecraftClient client;
    private final SkinForgeClient mod;
    // Keep both alive: GLFW only holds native pointers to them.
    private GLFWDropCallback callback;
    private GLFWDropCallback vanilla;

    DropHandler(MinecraftClient client, SkinForgeClient mod) {
        this.client = client;
        this.mod = mod;
    }

    void install() {
        callback = GLFWDropCallback.create(this::onDrop);
        vanilla = GLFW.glfwSetDropCallback(client.getWindow().getHandle(), callback);
    }

    private void onDrop(long window, int count, long names) {
        try {
            List<Path> files = new ArrayList<>();
            // The names are only valid during this call.
            for (int i = 0; i < count; i++) {
                try {
                    files.add(Path.of(GLFWDropCallback.getName(names, i)));
                } catch (InvalidPathException e) {
                    LOGGER.warn("Ignoring a dropped file with an unreadable path", e);
                }
            }
            Screen screen = client.currentScreen;
            boolean supported = files.stream().anyMatch(file -> AssetType.fromName(file.toString()) != null);
            if (screen instanceof SkinForgeScreen || supported && !(screen instanceof PackScreen)) {
                client.execute(() -> mod.importDroppedFiles(files));
                return;
            }
        } catch (RuntimeException e) {
            // An exception must never travel back into native code.
            LOGGER.error("Could not read dropped files", e);
            return;
        }
        if (vanilla != null) {
            vanilla.invoke(window, count, names);
        }
    }
}
