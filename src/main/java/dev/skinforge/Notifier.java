package dev.skinforge;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.toast.SystemToast;
import net.minecraft.text.Text;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Small toasts. Safe to call from any thread. */
public final class Notifier {
    private static final Logger LOGGER = LoggerFactory.getLogger("SkinForge");
    private static final SystemToast.Type INFO = new SystemToast.Type(3500L);
    private static final SystemToast.Type ERROR = new SystemToast.Type(7000L);

    private Notifier() {
    }

    public static void info(Text message) {
        show(INFO, Text.literal("SkinForge"), message);
    }

    public static void error(String subject, Throwable error) {
        Text message;
        if (error instanceof SkinForgeException expected) {
            LOGGER.warn("{}: {}", subject, expected.translationKey());
            message = Text.translatable(expected.translationKey(), expected.args());
        } else {
            LOGGER.error("Unexpected problem with {}", subject, error);
            message = Text.translatable("skinforge.error.unexpected");
        }
        show(ERROR, Text.translatable("skinforge.toast.error", subject), message);
    }

    private static void show(SystemToast.Type type, Text title, Text message) {
        MinecraftClient client = MinecraftClient.getInstance();
        client.execute(() -> {
            // Long texts do not fit in an updated toast, so replace it with a fresh, wrapped one.
            SystemToast.hide(client.getToastManager(), type);
            client.getToastManager().add(SystemToast.create(client, type, title, message));
        });
    }
}
