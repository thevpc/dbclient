package net.thevpc.dbclient.core.plugin;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Curated plugin catalog discovery. Entries come from a bundled TSV resource and optionally from
 * a user-provided catalog (local path, {@code file:} URI or HTTP(S) URL configured with
 * {@code plugins.catalog}). Coordinates remain standard Maven/Nuts coordinates, so installing a
 * catalog entry simply adds the coordinate and reloads through {@code DbPluginLoader}.
 */
public final class DbPluginCatalog {
    public record Entry(String id, String name, String coordinate, String category, String description) {
    }

    private static final String RESOURCE = "/net/thevpc/dbclient/core/plugin-catalog.tsv";

    private DbPluginCatalog() {
    }

    public static List<Entry> load() {
        return load((String) null);
    }

    public static List<Entry> load(Path extraCatalog) {
        return load(extraCatalog == null ? null : extraCatalog.toString());
    }

    public static List<Entry> load(String extraSource) {
        Map<String, Entry> merged = new LinkedHashMap<>();
        try (InputStream in = DbPluginCatalog.class.getResourceAsStream(RESOURCE)) {
            if (in != null) {
                parse(new String(in.readAllBytes(), StandardCharsets.UTF_8), "bundled", merged);
            }
        } catch (IOException ignored) {
        }
        if (extraSource != null && !extraSource.isBlank()) {
            String source = extraSource.trim();
            try {
                if (source.startsWith("http://") || source.startsWith("https://")) {
                    HttpClient client = HttpClient.newBuilder()
                            .connectTimeout(Duration.ofSeconds(4))
                            .followRedirects(HttpClient.Redirect.NORMAL)
                            .build();
                    HttpRequest request = HttpRequest.newBuilder(URI.create(source))
                            .timeout(Duration.ofSeconds(6))
                            .GET().build();
                    HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                    if (response.statusCode() >= 200 && response.statusCode() < 300) {
                        parse(response.body(), source, merged);
                    }
                } else {
                    String path = source;
                    if (path.startsWith("file:")) {
                        path = path.substring("file:".length());
                    }
                    Path file = Path.of(path);
                    if (Files.isRegularFile(file)) {
                        parse(Files.readString(file, StandardCharsets.UTF_8), source, merged);
                    }
                }
            } catch (IOException | InterruptedException | RuntimeException ignored) {
                if (ignored instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
            }
        }
        return new ArrayList<>(merged.values());
    }

    private static void parse(String text, String origin, Map<String, Entry> merged) {
        if (text == null) {
            return;
        }
        for (String raw : text.split("\\R")) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            String[] parts = line.split("\\t", -1);
            if (parts.length < 3) {
                continue;
            }
            String id = parts[0].trim();
            String name = parts[1].trim();
            String coordinate = parts[2].trim();
            String category = parts.length > 3 ? parts[3].trim() : "";
            String description = parts.length > 4 ? parts[4].trim() : "";
            if (id.isEmpty() || name.isEmpty() || coordinate.isEmpty()) {
                continue;
            }
            merged.put(coordinate, new Entry(id, name, coordinate, category, description));
        }
    }
}
