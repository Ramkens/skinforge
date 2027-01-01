package dev.skinforge.model;

import dev.skinforge.SkinForgeException;
import dev.skinforge.net.AssetDownloader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.stream.Stream;

/**
 * The asset cache. Files are read, parsed and decoded on background threads; textures are created
 * and the cache state is changed on the render thread only.
 */
public final class ModelLoader {
    private static final Logger LOGGER = LoggerFactory.getLogger("SkinForge/Models");

    public record LibraryFile(String name, AssetType type) {
    }

    private record Decoded(NativeImage skin, boolean slim, CustomPlayerModel model, List<NativeImage> textures) {
        void close() {
            if (skin != null) {
                skin.close();
            }
            textures.stream().filter(java.util.Objects::nonNull).forEach(NativeImage::close);
        }
    }

    private static final class Entry {
        private LoadedAsset asset;
        private boolean failed;
    }

    private final MinecraftClient client;
    private final Path directory;
    private final BiConsumer<String, Throwable> errorHandler;
    private final ExecutorService workers = Executors.newCachedThreadPool(task -> {
        Thread thread = new Thread(task, "SkinForge-Worker");
        thread.setDaemon(true);
        return thread;
    });
    private final Map<String, Entry> entries = new HashMap<>();
    private List<LibraryFile> library = List.of();
    private int libraryVersion;
    private int nextTextureId;

    public ModelLoader(MinecraftClient client, Path directory, BiConsumer<String, Throwable> errorHandler) {
        this.client = client;
        this.directory = directory;
        this.errorHandler = errorHandler;
    }

    /** Returns the asset when it is ready. The first call starts loading, later calls are a map lookup. */
    public LoadedAsset get(String fileName) {
        Entry entry = entries.get(fileName);
        if (entry == null) {
            entry = new Entry();
            entries.put(fileName, entry);
            load(fileName, entry);
        }
        return entry.asset;
    }

    public boolean hasFailed(String fileName) {
        Entry entry = entries.get(fileName);
        return entry != null && entry.failed;
    }

    public List<LibraryFile> library() {
        return library;
    }

    /** Changes whenever the file list changes, so the UI knows when to rebuild. */
    public int libraryVersion() {
        return libraryVersion;
    }

    public void refreshLibrary() {
        run(this::scan).whenCompleteAsync((files, error) -> {
            if (error != null) {
                LOGGER.error("Could not list {}", directory, error);
            } else {
                library = files;
                libraryVersion++;
            }
        }, client);
    }

    /** Copies a file into the cache. Completes with the cached file name. */
    public CompletableFuture<String> importFile(Path source, Path textureForObj) {
        return finishImport(run(() -> importFileBlocking(source, textureForObj)));
    }

    /** Accepts a link, a path to a local file, or the text of a .bbmodel/.obj file. */
    public CompletableFuture<String> importText(String text) {
        CompletableFuture<String> task = run(() -> {
            String trimmed = text.strip();
            if (trimmed.isEmpty()) {
                throw new SkinForgeException("skinforge.error.clipboard_empty");
            }
            if (AssetDownloader.isUrl(trimmed)) {
                AssetDownloader.Download download = AssetDownloader.fetch(trimmed);
                return store(download.name(), download.data(), null);
            }
            Path file = localFile(trimmed);
            if (file != null) {
                return importFileBlocking(file, null);
            }
            byte[] data = trimmed.getBytes(StandardCharsets.UTF_8);
            if (AssetFiles.sniff(data) == null) {
                throw new SkinForgeException("skinforge.error.clipboard_unknown");
            }
            return store("clipboard", data, null);
        });
        return finishImport(task.orTimeout(120, TimeUnit.SECONDS));
    }

    public CompletableFuture<Void> delete(String fileName) {
        return run(() -> {
            Files.deleteIfExists(resolve(fileName));
            Files.deleteIfExists(resolve(fileName + AssetFiles.TEXTURE_SUFFIX));
            return null;
        }).thenRunAsync(() -> {
            unload(fileName);
            refreshLibrary();
        }, client);
    }

    private CompletableFuture<String> finishImport(CompletableFuture<String> task) {
        return task.thenApplyAsync(name -> {
            // Forget the old version so that re-importing a file updates it live.
            unload(name);
            refreshLibrary();
            return name;
        }, client);
    }

    private void unload(String fileName) {
        Entry entry = entries.remove(fileName);
        if (entry != null && entry.asset != null) {
            entry.asset.ownedTextures().forEach(client.getTextureManager()::destroyTexture);
            entry.asset = null;
        }
    }

    private void load(String fileName, Entry entry) {
        run(() -> decode(fileName)).whenCompleteAsync((decoded, error) -> {
            if (entries.get(fileName) != entry) {
                // Deleted or replaced while loading.
                if (decoded != null) {
                    decoded.close();
                }
                return;
            }
            if (error == null) {
                try {
                    entry.asset = upload(decoded);
                    return;
                } catch (RuntimeException e) {
                    error = e;
                }
            }
            entry.failed = true;
            errorHandler.accept(fileName, unwrap(error));
        }, client);
    }

    private LoadedAsset upload(Decoded decoded) {
        if (decoded.skin() != null) {
            return new LoadedAsset.Skin(register(decoded.skin()), decoded.slim());
        }
        List<Identifier> ids = new ArrayList<>();
        for (NativeImage image : decoded.textures()) {
            ids.add(image == null ? null : register(image));
        }
        return new LoadedAsset.Model(decoded.model(), Collections.unmodifiableList(ids));
    }

    private Identifier register(NativeImage image) {
        Identifier id = Identifier.of("skinforge", "dynamic/" + nextTextureId++);
        client.getTextureManager().registerTexture(id, new NativeImageBackedTexture(id::toString, image));
        return id;
    }

    private Decoded decode(String fileName) throws IOException, SkinForgeException {
        Path file = resolve(fileName);
        if (!Files.isRegularFile(file)) {
            throw new SkinForgeException("skinforge.error.file_missing");
        }
        byte[] data = readLimited(file);
        AssetType type = AssetType.fromName(fileName);
        if (type == AssetType.PNG) {
            int[] size = AssetFiles.pngSize(data);
            AssetFiles.checkSkinSize(size[0], size[1]);
            NativeImage image = SkinImages.upgradeLegacy(readImage(data));
            return new Decoded(image, SkinImages.isSlim(image), null, List.of());
        }

        CustomPlayerModel model = parseModel(type, data);
        List<NativeImage> images = new ArrayList<>();
        try {
            Path separateFile = resolve(fileName + AssetFiles.TEXTURE_SUFFIX);
            byte[] separate = Files.isRegularFile(separateFile) ? readLimited(separateFile) : null;
            for (CustomPlayerModel.EmbeddedTexture texture : model.textures()) {
                byte[] png = texture.png();
                if (png == null) {
                    png = images.isEmpty() && separate != null ? separate : sameNameTexture(texture.name());
                }
                images.add(png == null ? null : readImage(png));
            }
            if (model.textures().isEmpty() && separate != null) {
                images.add(readImage(separate));
            }
        } catch (IOException | SkinForgeException | RuntimeException e) {
            images.stream().filter(java.util.Objects::nonNull).forEach(NativeImage::close);
            throw e;
        }
        return new Decoded(null, false, model, images);
    }

    /** A .bbmodel saved without embedded textures can use a cached .png of the same name. */
    private byte[] sameNameTexture(String textureName) throws IOException, SkinForgeException {
        Path file = resolve(AssetFiles.cleanName(textureName, AssetType.PNG));
        return Files.isRegularFile(file) ? readLimited(file) : null;
    }

    private static NativeImage readImage(byte[] png) throws SkinForgeException {
        AssetFiles.pngSize(png);
        try {
            return NativeImage.read(new ByteArrayInputStream(png));
        } catch (IOException | RuntimeException e) {
            throw new SkinForgeException(e, "skinforge.error.png_invalid");
        }
    }

    private static CustomPlayerModel parseModel(AssetType type, byte[] data) throws SkinForgeException {
        String text = new String(data, StandardCharsets.UTF_8);
        if (text.startsWith("\uFEFF")) {
            text = text.substring(1);
        }
        return type == AssetType.OBJ ? ObjModelParser.parse(text) : BbModelParser.parse(text);
    }

    private String importFileBlocking(Path source, Path textureForObj) throws IOException, SkinForgeException {
        String name = source.getFileName() == null ? "" : source.getFileName().toString();
        AssetType type = AssetType.fromName(name);
        if (type == null) {
            throw new SkinForgeException("skinforge.error.unsupported", name);
        }
        if (!Files.isRegularFile(source)) {
            throw new SkinForgeException("skinforge.error.file_missing");
        }
        byte[] texture = null;
        Path found = switch (type) {
            case OBJ -> textureForObj != null ? textureForObj : findObjTexture(source);
            case BBMODEL -> findBbTexture(source);
            case PNG -> null;
        };
        if (found != null) {
            texture = readLimited(found);
        }
        return store(name, readLimited(source), texture);
    }

    /** Validates the data completely before it replaces anything in the cache. */
    private String store(String suggestedName, byte[] data, byte[] texture) throws IOException, SkinForgeException {
        AssetType type = AssetFiles.sniff(data);
        if (type == null) {
            type = AssetType.fromName(suggestedName);
        }
        if (type == null) {
            throw new SkinForgeException("skinforge.error.unsupported", suggestedName);
        }
        if (type == AssetType.PNG) {
            int[] size = AssetFiles.pngSize(data);
            AssetFiles.checkSkinSize(size[0], size[1]);
            readImage(data).close();
        } else {
            parseModel(type, data);
        }
        if (texture != null) {
            readImage(texture).close();
        }

        String name = AssetFiles.cleanName(suggestedName, type);
        write(resolve(name), data);
        if (texture != null) {
            write(resolve(name + AssetFiles.TEXTURE_SUFFIX), texture);
        }
        return name;
    }

    private static Path findObjTexture(Path obj) throws IOException, SkinForgeException {
        String name = obj.getFileName().toString();
        Path sameName = obj.resolveSibling(name.substring(0, name.length() - 4) + ".png");
        if (Files.isRegularFile(sameName)) {
            return sameName;
        }
        try {
            String library = ObjModelParser.materialLibrary(new String(readLimited(obj), StandardCharsets.UTF_8));
            Path mtl = library == null ? null : obj.resolveSibling(library);
            if (mtl != null && Files.isRegularFile(mtl)) {
                String map = ObjModelParser.diffuseTexture(new String(readLimited(mtl), StandardCharsets.UTF_8));
                Path texture = map == null ? null : mtl.resolveSibling(map);
                if (texture != null && Files.isRegularFile(texture)) {
                    return texture;
                }
            }
        } catch (InvalidPathException e) {
            LOGGER.debug("Ignoring the material path in {}", obj, e);
        }
        return null;
    }

    /** Looks next to a .bbmodel for its texture when the project does not embed one. */
    private static Path findBbTexture(Path source) throws IOException, SkinForgeException {
        CustomPlayerModel model = parseModel(AssetType.BBMODEL, readLimited(source));
        if (model.textures().isEmpty() || model.textures().getFirst().png() != null) {
            return null;
        }
        String name = AssetFiles.cleanName(model.textures().getFirst().name(), AssetType.PNG);
        Path file = source.resolveSibling(name);
        return Files.isRegularFile(file) ? file : null;
    }

    private static Path localFile(String text) {
        try {
            String path = text.replaceAll("^\"|\"$", "");
            Path file = path.startsWith("file:") ? Path.of(java.net.URI.create(path)) : Path.of(path);
            return file.isAbsolute() && Files.isRegularFile(file) ? file : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private List<LibraryFile> scan() throws IOException {
        Files.createDirectories(directory);
        try (Stream<Path> files = Files.list(directory)) {
            return files.filter(Files::isRegularFile)
                .map(file -> file.getFileName().toString())
                .filter(name -> AssetType.fromName(name) != null && !name.endsWith(AssetFiles.TEXTURE_SUFFIX))
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .map(name -> new LibraryFile(name, AssetType.fromName(name)))
                .toList();
        }
    }

    /** Names can come from an edited config file, so never let them leave the cache directory. */
    private Path resolve(String fileName) throws SkinForgeException {
        try {
            Path file = directory.resolve(fileName).normalize();
            if (directory.normalize().equals(file.getParent())) {
                return file;
            }
        } catch (InvalidPathException e) {
            LOGGER.debug("Invalid asset name {}", fileName, e);
        }
        throw new SkinForgeException("skinforge.error.file_missing");
    }

    private static byte[] readLimited(Path file) throws IOException, SkinForgeException {
        if (Files.size(file) > AssetFiles.MAX_BYTES) {
            throw new SkinForgeException("skinforge.error.file_too_large", AssetFiles.MAX_BYTES / 1024 / 1024);
        }
        return Files.readAllBytes(file);
    }

    private static void write(Path file, byte[] data) throws IOException {
        if (Files.isRegularFile(file) && Arrays.equals(Files.readAllBytes(file), data)) {
            return;
        }
        Files.createDirectories(file.getParent());
        Path temp = Files.createTempFile(file.getParent(), "import", ".tmp");
        try {
            Files.write(temp, data);
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private <T> CompletableFuture<T> run(Callable<T> task) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return task.call();
            } catch (Exception e) {
                throw new CompletionException(e);
            }
        }, workers);
    }

    public static Throwable unwrap(Throwable error) {
        Throwable current = error;
        while (current instanceof CompletionException && current.getCause() != null) {
            current = current.getCause();
        }
        return current;
    }
}
