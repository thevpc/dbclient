package net.thevpc.dbclient.desktop;

import net.thevpc.dbclient.core.config.DbConfig;
import net.thevpc.dbclient.core.plugin.DbClientContext;
import net.thevpc.dbclient.core.plugin.DbClientPlugin;
import net.thevpc.dbclient.core.plugin.DbClientRegistry;
import net.thevpc.dbclient.core.plugin.DbPluginLoader;
import net.thevpc.dbclient.core.spi.DbDriverManager;
import net.thevpc.dbclient.desktop.api.DbDesktopPlugin;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Desktop micro-kernel. Plugins are Maven coordinates (plus built-ins discovered on the
 * classpath); Nuts resolves and loads them through {@code NServiceLoader}/{@code NClassLoader}.
 * Supports hot reloading of plugins at runtime.
 */
public final class DbClientKernel implements AutoCloseable {
    public record PluginInfo(String id, String name, String version, String description,
                             String className, String source) {
    }

    private final DbConfig config;
    private final DbClientRegistry registry = new DbClientRegistry();
    private final DbClientContext coreContext;
    private final DbDesktopContext desktopContext;
    private final List<DbClientPlugin> plugins = new ArrayList<>();
    private final List<PluginInfo> pluginInfos = new ArrayList<>();
    private final List<String> warnings = new ArrayList<>();
    private List<String> pluginCoordinates;
    private final List<String> extraCoordinates;
    private final DbDriverManager driverManager;
    private DbPluginLoader.LoadResult loaded;

    public DbClientKernel() {
        this(new DbConfig(), null);
    }

    public DbClientKernel(DbConfig config, List<String> extraCoordinates) {
        this.config = config == null ? new DbConfig() : config;
        this.extraCoordinates = extraCoordinates == null ? List.of() : List.copyOf(extraCoordinates);
        this.pluginCoordinates = resolveCoordinates(this.config, this.extraCoordinates);
        this.coreContext = new DbClientContext(registry, this.config);
        this.desktopContext = new DbDesktopContext(coreContext);
        this.driverManager = new DbDriverManager(registry);
        loadPlugins();
    }

    private void loadPlugins() {
        this.loaded = DbPluginLoader.load(pluginCoordinates);
        this.warnings.addAll(loaded.warnings());
        for (DbPluginLoader.Loaded entry : loaded.loaded()) {
            DbClientPlugin plugin = entry.plugin();
            try {
                plugin.init(coreContext);
                if (plugin instanceof DbDesktopPlugin desktopPlugin) {
                    desktopPlugin.initDesktop(desktopContext);
                }
                plugins.add(plugin);
                pluginInfos.add(new PluginInfo(plugin.id(), plugin.name(), plugin.version(),
                        plugin.description(), plugin.getClass().getName(), entry.source()));
            } catch (RuntimeException e) {
                warnings.add("Plugin '" + safeId(plugin) + "' failed to initialize: " + e);
                e.printStackTrace(System.err);
            }
        }
    }

    private void disposePlugins() {
        for (int i = plugins.size() - 1; i >= 0; i--) {
            try {
                plugins.get(i).dispose();
            } catch (RuntimeException ignored) {
            }
        }
        plugins.clear();
        pluginInfos.clear();
        warnings.clear();
        registry.clear();
    }

    /** Disposes all plugins, clears the registry and reloads coordinates from configuration. */
    public synchronized void reload() {
        disposePlugins();
        this.pluginCoordinates = resolveCoordinates(config, extraCoordinates);
        loadPlugins();
    }

    private static String safeId(DbClientPlugin p) {
        try {
            return p.id();
        } catch (RuntimeException e) {
            return p.getClass().getName();
        }
    }

    public static List<String> resolveCoordinates(DbConfig config, List<String> extra) {
        Set<String> all = new LinkedHashSet<>();
        if (config != null) {
            all.addAll(config.pluginCoordinates());
        }
        if (extra != null) {
            for (String c : extra) {
                if (c != null && !c.isBlank()) {
                    all.add(c.trim());
                }
            }
        }
        String override = System.getProperty("dbclient.plugins");
        if (override != null && !override.isBlank()) {
            for (String part : override.split("[,;\\n]")) {
                if (!part.isBlank()) {
                    all.add(part.trim());
                }
            }
        }
        return List.copyOf(all);
    }

    public DbConfig config() {
        return config;
    }

    public DbClientRegistry registry() {
        return registry;
    }

    public DbClientContext coreContext() {
        return coreContext;
    }

    public DbDesktopContext desktopContext() {
        return desktopContext;
    }

    public DbDriverManager driverManager() {
        return driverManager;
    }

    public List<PluginInfo> plugins() {
        return List.copyOf(pluginInfos);
    }

    public List<String> warnings() {
        return List.copyOf(warnings);
    }

    public List<String> pluginCoordinates() {
        return pluginCoordinates;
    }

    public int pluginCount() {
        return plugins.size();
    }

    @Override
    public synchronized void close() {
        disposePlugins();
    }
}
