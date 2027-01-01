package dev.skinforge.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Loads and saves configs. State is only touched on the game thread. Disk access runs on one
 * background thread, which keeps saves and loads in order.
 */
public class ConfigManager {
    private static final Logger LOGGER = LoggerFactory.getLogger("SkinForge/Config");
    private static final int SAVE_DELAY_TICKS = 20;

    private final Path root;
    private final ExecutorService io = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "SkinForge-Config");
        thread.setDaemon(true);
        return thread;
    });

    private String scope;
    private ServerConfig server = new ServerConfig();
    private FriendList friends = new FriendList();
    private boolean loading;
    private boolean serverDirty;
    private boolean friendsDirty;
    private int ticksSinceChange;

    public ConfigManager(Path root) {
        this.root = root;
    }

    public Path modelsDir() {
        return root.resolve("models");
    }

    public Path serverFile(String key) {
        return root.resolve("servers").resolve(key + ".json");
    }

    public Path friendsFile() {
        return root.resolve("friends.json");
    }

    public ServerConfig server() {
        return server;
    }

    public FriendList friends() {
        return friends;
    }

    public String scope() {
        return scope;
    }

    public boolean isLoading() {
        return loading;
    }

    public CompletableFuture<FriendList> readFriends() {
        return CompletableFuture.supplyAsync(() -> read(friendsFile(), FriendList::fromJson, FriendList::new), io);
    }

    public void setFriends(FriendList loaded) {
        friends = loaded;
    }

    /** Switches to another server. Until the file is read, an empty config is used. */
    public CompletableFuture<ServerConfig> enterScope(String key) {
        flush();
        scope = key;
        server = new ServerConfig();
        loading = true;
        return CompletableFuture.supplyAsync(() -> read(serverFile(key), ServerConfig::fromJson, ServerConfig::new), io);
    }

    /** Called on the game thread with the result of {@link #enterScope}. */
    public void finishLoading(String key, ServerConfig loaded) {
        if (key.equals(scope)) {
            server = loaded;
            loading = false;
        }
    }

    public void leaveScope() {
        flush();
        scope = null;
        loading = false;
        server = new ServerConfig();
    }

    public void markServerDirty() {
        serverDirty = true;
        ticksSinceChange = 0;
    }

    public void markFriendsDirty() {
        friendsDirty = true;
        ticksSinceChange = 0;
    }

    /** Saves shortly after the last change, so dragging a slider does not hammer the disk. */
    public void tick() {
        if ((serverDirty || friendsDirty) && ++ticksSinceChange >= SAVE_DELAY_TICKS) {
            flush();
        }
    }

    public void flush() {
        if (serverDirty && scope != null && !loading) {
            String json = server.toJson();
            Path file = serverFile(scope);
            io.execute(() -> write(file, json));
        }
        serverDirty = false;
        if (friendsDirty) {
            String json = friends.toJson();
            io.execute(() -> write(friendsFile(), json));
            friendsDirty = false;
        }
    }

    /** Writes pending changes and waits briefly, used when the game closes. */
    public void close() {
        flush();
        io.shutdown();
        try {
            if (!io.awaitTermination(3, TimeUnit.SECONDS)) {
                LOGGER.warn("Timed out while saving the config");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static <T> T read(Path file, Function<String, T> parser, Supplier<T> fallback) {
        if (!Files.isRegularFile(file)) {
            return fallback.get();
        }
        try {
            return parser.apply(Files.readString(file, StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            LOGGER.error("Could not read {}, using defaults. The broken file is kept as .bak", file, e);
            try {
                Files.move(file, file.resolveSibling(file.getFileName() + ".bak"), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException moveError) {
                LOGGER.warn("Could not back up {}", file, moveError);
            }
            return fallback.get();
        }
    }

    private static void write(Path file, String json) {
        try {
            Files.createDirectories(file.getParent());
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(temp, json, StandardCharsets.UTF_8);
            try {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            LOGGER.error("Could not save {}", file, e);
        }
    }
}
