package dev.skinforge;

import dev.skinforge.config.Assignment;
import dev.skinforge.config.ConfigManager;
import dev.skinforge.config.ServerConfig;
import dev.skinforge.config.ServerKeys;
import dev.skinforge.gui.SkinForgeScreen;
import dev.skinforge.gui.Target;
import dev.skinforge.model.AssetType;
import dev.skinforge.model.ModelLoader;
import dev.skinforge.render.PlayerAppearances;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public final class SkinForgeClient implements ClientModInitializer {
    public static final String MOD_ID = "skinforge";

    private static SkinForgeClient instance;

    private MinecraftClient client;
    private ConfigManager config;
    private ModelLoader models;
    private KeyBinding openKey;
    private KeyBinding panicKey;
    private int ticks;

    /** Null until the mod is initialised. */
    public static @Nullable SkinForgeClient get() {
        return instance;
    }

    @Override
    public void onInitializeClient() {
        client = MinecraftClient.getInstance();
        config = new ConfigManager(FabricLoader.getInstance().getConfigDir().resolve(MOD_ID));
        models = new ModelLoader(client, config.modelsDir(), Notifier::error);

        KeyBinding.Category category = KeyBinding.Category.create(Identifier.of(MOD_ID, "main"));
        openKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.skinforge.open", GLFW.GLFW_KEY_B, category));
        panicKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.skinforge.panic", GLFW.GLFW_KEY_F8, category));

        DropHandler drops = new DropHandler(client, this);
        ClientLifecycleEvents.CLIENT_STARTED.register(started -> {
            drops.install();
            models.refreshLibrary();
            config.readFriends().thenAcceptAsync(config::setFriends, client);
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(stopping -> config.close());
        ClientTickEvents.END_CLIENT_TICK.register(ticked -> tick());
        ClientPlayConnectionEvents.JOIN.register((handler, sender, joined) -> client.execute(this::enterServer));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, left) -> client.execute(() -> {
            config.leaveScope();
            PlayerAppearances.clear();
        }));
        instance = this;
    }

    private void tick() {
        while (openKey.wasPressed()) {
            if (client.currentScreen == null && client.player != null) {
                client.setScreen(new SkinForgeScreen(this));
            }
        }
        while (panicKey.wasPressed()) {
            togglePanic();
        }
        config.tick();
        if (++ticks % 20 == 0) {
            PlayerAppearances.dropStalePhysics();
        }
    }

    private void enterServer() {
        String key = currentServerKey();
        config.enterScope(key).thenAcceptAsync(loaded -> config.finishLoading(key, loaded), client);
    }

    private String currentServerKey() {
        if (client.isInSingleplayer()) {
            return ServerKeys.SINGLEPLAYER;
        }
        ServerInfo server = client.getCurrentServerEntry();
        if (server == null) {
            return ServerKeys.fromAddress(null);
        }
        // Realms get a new address on every start, their name is stable.
        return ServerKeys.fromAddress(server.isRealm() ? "realm_" + server.name : server.address);
    }

    public ConfigManager config() {
        return config;
    }

    public ModelLoader models() {
        return models;
    }

    public KeyBinding openKey() {
        return openKey;
    }

    public KeyBinding panicKey() {
        return panicKey;
    }

    public @Nullable UUID selfUuid() {
        return client.player == null ? null : client.player.getUuid();
    }

    /** Turns every override off or back on. Nothing in the config is lost. */
    public void togglePanic() {
        boolean enabled = !PlayerAppearances.isEnabled();
        PlayerAppearances.setEnabled(enabled);
        Notifier.info(Text.translatable(enabled ? "skinforge.toast.enabled" : "skinforge.toast.disabled"));
    }

    void importDroppedFiles(List<Path> files) {
        List<Path> supported = files.stream().filter(file -> AssetType.fromName(file.toString()) != null).toList();
        if (supported.isEmpty()) {
            Notifier.error(files.isEmpty() ? "?" : String.valueOf(files.getFirst().getFileName()),
                new SkinForgeException("skinforge.error.unsupported", ""));
            return;
        }
        Target target = currentTarget();

        // An .obj dropped together with one .png means "this is its texture".
        List<Path> models3d = supported.stream().filter(file -> AssetType.fromName(file.toString()) != AssetType.PNG).toList();
        List<Path> images = supported.stream().filter(file -> AssetType.fromName(file.toString()) == AssetType.PNG).toList();
        if (models3d.size() == 1 && images.size() == 1 && AssetType.fromName(models3d.getFirst().toString()) == AssetType.OBJ) {
            finishImport(models3d.getFirst().getFileName().toString(), models.importFile(models3d.getFirst(), images.getFirst()), target);
            return;
        }

        // Everything goes to the library, one file is applied: the first model, or else the first skin.
        Path chosen = models3d.isEmpty() ? images.getFirst() : models3d.getFirst();
        for (Path file : supported) {
            finishImport(file.getFileName().toString(), models.importFile(file, null), file == chosen ? target : null);
        }
    }

    public void importClipboard(@Nullable Target target) {
        Notifier.info(Text.translatable("skinforge.toast.loading"));
        finishImport(Text.translatable("skinforge.clipboard").getString(), models.importText(client.keyboard.getClipboard()), target);
    }

    private void finishImport(String subject, CompletableFuture<String> task, @Nullable Target target) {
        task.whenCompleteAsync((name, error) -> {
            if (error != null) {
                Notifier.error(subject, ModelLoader.unwrap(error));
            } else if (target != null && client.player != null) {
                apply(target, name);
            } else {
                Notifier.info(Text.translatable("skinforge.toast.imported", name));
            }
        }, client);
    }

    /** Where a dropped or pasted file goes: what is open in the menu, otherwise the player. */
    private @Nullable Target currentTarget() {
        return client.currentScreen instanceof SkinForgeScreen screen ? screen.importTarget() : Target.self(client);
    }

    public void apply(Target target, String asset) {
        ServerConfig server = config.server();
        if (target.isGlobal()) {
            server.global.assignment.asset = asset;
            server.global.enabled = true;
        } else {
            server.setPlayer(target.uuid(), target.name(), asset);
        }
        config.markServerDirty();
        if (!PlayerAppearances.isEnabled()) {
            PlayerAppearances.setEnabled(true);
        }
        Notifier.info(target.isGlobal()
            ? Text.translatable("skinforge.toast.applied_global", asset)
            : Text.translatable("skinforge.toast.applied", asset, target.name()));
    }

    public void reset(Target target) {
        if (target.isGlobal()) {
            config.server().resetGlobal();
        } else {
            config.server().removePlayer(target.uuid(), target.name());
        }
        config.markServerDirty();
    }

    /** The settings the sliders edit, or null when the target has no override of its own. */
    public @Nullable Assignment assignment(@Nullable Target target) {
        if (target == null) {
            return null;
        }
        return target.isGlobal() ? config.server().global.assignment : config.server().findPlayer(target.uuid(), target.name());
    }

    public void deleteAsset(String asset) {
        models.delete(asset).whenCompleteAsync((done, error) -> {
            if (error != null) {
                Notifier.error(asset, ModelLoader.unwrap(error));
                return;
            }
            config.server().forgetAsset(asset);
            config.markServerDirty();
            Notifier.info(Text.translatable("skinforge.toast.deleted", asset));
        }, client);
    }
}
