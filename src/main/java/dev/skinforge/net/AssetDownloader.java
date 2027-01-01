package dev.skinforge.net;

import dev.skinforge.SkinForgeException;
import dev.skinforge.model.AssetFiles;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Blocking download with size and time limits. Always call it from a background thread. */
public final class AssetDownloader {
    private static final Pattern FILE_NAME = Pattern.compile("filename=\"?([^\";]+)\"?", Pattern.CASE_INSENSITIVE);

    public record Download(String name, byte[] data) {
    }

    private AssetDownloader() {
    }

    public static boolean isUrl(String text) {
        return text.regionMatches(true, 0, "http://", 0, 7) || text.regionMatches(true, 0, "https://", 0, 8);
    }

    public static URI parseUrl(String text) throws SkinForgeException {
        try {
            URI uri = new URI(text.strip().replace(" ", "%20"));
            if (uri.getHost() == null || !isUrl(uri.toString())) {
                throw new SkinForgeException("skinforge.error.bad_url");
            }
            return uri;
        } catch (URISyntaxException e) {
            throw new SkinForgeException(e, "skinforge.error.bad_url");
        }
    }

    public static Download fetch(String url) throws SkinForgeException {
        URI uri = parseUrl(url);
        try (HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build()) {
            HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(30))
                .header("User-Agent", "SkinForge-Mod")
                .GET()
                .build();
            HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream body = response.body()) {
                if (response.statusCode() != 200) {
                    throw new SkinForgeException("skinforge.error.http_status", response.statusCode());
                }
                byte[] data = body.readNBytes(AssetFiles.MAX_BYTES + 1);
                if (data.length > AssetFiles.MAX_BYTES) {
                    client.shutdownNow();
                    throw new SkinForgeException("skinforge.error.file_too_large", AssetFiles.MAX_BYTES / 1024 / 1024);
                }
                return new Download(fileName(response), data);
            }
        } catch (IOException | IllegalArgumentException e) {
            throw new SkinForgeException(e, "skinforge.error.download");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SkinForgeException(e, "skinforge.error.download");
        }
    }

    private static String fileName(HttpResponse<?> response) {
        String disposition = response.headers().firstValue("Content-Disposition").orElse("");
        Matcher matcher = FILE_NAME.matcher(disposition);
        if (matcher.find()) {
            return matcher.group(1);
        }
        String path = response.uri().getRawPath();
        String name = path == null ? "" : path.substring(path.lastIndexOf('/') + 1);
        return URLDecoder.decode(name.replace("+", "%2B"), StandardCharsets.UTF_8);
    }
}
