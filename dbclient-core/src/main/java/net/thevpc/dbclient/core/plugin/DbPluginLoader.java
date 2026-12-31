package net.thevpc.dbclient.core.plugin;

import net.thevpc.nuts.Nuts;
import net.thevpc.nuts.artifact.NClasspathEntry;
import net.thevpc.nuts.artifact.NId;
import net.thevpc.nuts.ext.NServiceLoader;
import net.thevpc.nuts.reflect.NClassLoader;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Discovers {@link DbClientPlugin} implementations through Nuts:
 * <ul>
 *     <li>Built-in plugins are found with {@link NServiceLoader} on the application class loader.</li>
 *     <li>External plugins are declared as Maven coordinates ({@link NId}); Nuts resolves and
 *     loads each coordinate into an {@link NClassLoader} (with transitive dependencies), and
 *     {@link NServiceLoader} discovers the plugin classes from
 *     {@code META-INF/services/net.thevpc.dbclient.core.plugin.DbClientPlugin} inside that artifact.</li>
 * </ul>
 * Nuts owns installation, dependency resolution, caching and artifact loading. There is no plugin
 * download folder, no directory scanning and no ad-hoc {@code URLClassLoader}.
 */
public final class DbPluginLoader {
    private DbPluginLoader() {
    }

    /** A discovered plugin together with the Maven coordinate (or "built-in") it came from. */
    public record Loaded(DbClientPlugin plugin, String source) {
    }

    public static LoadResult load(List<String> coordinates) {
        Nuts.require();
        List<Loaded> plugins = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        Set<String> ids = new HashSet<>();

        // 1) built-ins and any plugin already present on the application classpath
        try {
            for (DbClientPlugin plugin : NServiceLoader.of(DbClientPlugin.class, null,
                    DbClientPlugin.class.getClassLoader()).loadAll(null)) {
                addPlugin(plugin, "built-in", plugins, ids, warnings);
            }
        } catch (Throwable e) {
            warnings.add("Cannot enumerate built-in plugins: " + e);
        }

        // 2) external plugins declared by Maven coordinates
        if (coordinates != null) {
            for (String raw : coordinates) {
                if (raw == null || raw.isBlank()) {
                    continue;
                }
                String coordinate = raw.trim();
                try {
                    NId id = parseCoordinate(coordinate);
                    NClassLoader classLoader = NClassLoader.ofPreferred(
                            "dbclient-plugin-" + Integer.toHexString(coordinate.hashCode()),
                            DbClientPlugin.class.getClassLoader(),
                            NClasspathEntry.of(id));
                    List<DbClientPlugin> found = NServiceLoader.of(DbClientPlugin.class, null,
                            classLoader.asClassLoader()).loadAll(null);
                    if (found.isEmpty()) {
                        warnings.add("Plugin artifact '" + coordinate + "' declares no "
                                + DbClientPlugin.class.getName() + " service");
                    }
                    for (DbClientPlugin plugin : found) {
                        addPlugin(plugin, coordinate, plugins, ids, warnings);
                    }
                } catch (Throwable e) {
                    warnings.add("Cannot load plugin '" + coordinate + "': " + e.getMessage());
                }
            }
        }
        return new LoadResult(plugins, warnings);
    }

    /**
     * Accept both Maven {@code group:artifact:version} coordinates and Nuts
     * {@code group:artifact#version} coordinates. Nuts uses {@code #} to separate a single version.
     */
    public static NId parseCoordinate(String coordinate) {
        String c = coordinate == null ? "" : coordinate.trim();
        if (c.contains("#")) {
            return NId.of(c);
        }
        String[] parts = c.split(":");
        if (parts.length >= 3) {
            String version = parts[parts.length - 1].trim();
            StringBuilder head = new StringBuilder();
            for (int i = 0; i < parts.length - 1; i++) {
                if (i > 0) {
                    head.append(':');
                }
                head.append(parts[i].trim());
            }
            return NId.of(head + "#" + version);
        }
        return NId.of(c);
    }

    private static void addPlugin(DbClientPlugin plugin, String source, List<Loaded> plugins,
                                  Set<String> ids, List<String> warnings) {
        try {
            String id = plugin.id();
            if (id == null || id.isBlank()) {
                warnings.add("Skipping plugin with blank id from " + source);
                return;
            }
            if (!ids.add(id)) {
                // child class loaders also see parent service files, keep the first occurrence
                return;
            }
            plugins.add(new Loaded(plugin, source));
        } catch (RuntimeException e) {
            warnings.add("Invalid plugin from " + source + ": " + e);
        }
    }

    /** Loaded plugin records and non-fatal discovery warnings. */
    public static final class LoadResult {
        private final List<Loaded> loaded;
        private final List<String> warnings;

        LoadResult(List<Loaded> loaded, List<String> warnings) {
            this.loaded = List.copyOf(loaded);
            this.warnings = List.copyOf(warnings);
        }

        public List<Loaded> loaded() {
            return loaded;
        }

        public List<DbClientPlugin> plugins() {
            return loaded.stream().map(Loaded::plugin).toList();
        }

        public List<String> warnings() {
            return warnings;
        }
    }
}
