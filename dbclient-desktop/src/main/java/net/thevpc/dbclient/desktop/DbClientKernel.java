package net.thevpc.dbclient.desktop;

import net.thevpc.dbclient.core.config.DbConfig;
import net.thevpc.dbclient.core.plugin.DbClientContext;
import net.thevpc.dbclient.core.plugin.DbClientPlugin;
import net.thevpc.dbclient.core.plugin.DbClientRegistry;
import net.thevpc.dbclient.core.plugin.DbPluginLoader;
import net.thevpc.dbclient.core.spi.DbDriverManager;
import net.thevpc.dbclient.desktop.api.DbDesktopPlugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Desktop micro-kernel. Plugins are Maven coordinates (plus built-ins discovered on the
 * classpath); Nuts resolves and loads them through {@code NServiceLoader}/{@code NClassLoader}.
 * Supports enable/disable, dependency ordering/version checks and hot reloading.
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
    private final ScheduledTaskService scheduler;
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
        this.driverManager.setPooling(this.config.connectionPooling(), this.config.connectionPoolSize());
        loadPlugins();
        this.scheduler = new ScheduledTaskService(this);
        this.scheduler.start();
    }

    private void loadPlugins() {
        this.loaded = DbPluginLoader.load(pluginCoordinates);
        this.warnings.addAll(loaded.warnings());
        Map<String, DbPluginLoader.Loaded> byId = new LinkedHashMap<>();
        for (DbPluginLoader.Loaded entry : loaded.loaded()) {
            String id = safeId(entry.plugin());
            if (id == null || id.isBlank()) {
                warnings.add("Skipping plugin with blank id from " + entry.source());
                continue;
            }
            byId.putIfAbsent(id, entry);
        }
        // validate enabled/dependencies and compute initialization order
        List<DbPluginLoader.Loaded> ordered = new ArrayList<>();
        Set<String> visiting = new HashSet<>();
        Set<String> visited = new HashSet<>();
        for (String id : byId.keySet()) {
            orderPlugin(id, byId, ordered, visiting, visited);
        }
        for (DbPluginLoader.Loaded entry : ordered) {
            DbClientPlugin plugin = entry.plugin();
            String id = safeId(plugin);
            if (config.isPluginDisabled(id)) {
                warnings.add("Plugin '" + id + "' is disabled in configuration");
                continue;
            }
            Map<String, String> reqs = plugin.requiredPlugins();
            if (reqs != null) {
                String problem = checkRequirements(reqs, byId);
                if (problem != null) {
                    warnings.add("Plugin '" + id + "' skipped: " + problem);
                    continue;
                }
            }
            try {
                plugin.init(coreContext);
                if (plugin instanceof DbDesktopPlugin desktopPlugin) {
                    desktopPlugin.initDesktop(desktopContext);
                }
                plugins.add(plugin);
                pluginInfos.add(new PluginInfo(plugin.id(), plugin.name(), plugin.version(),
                        plugin.description(), plugin.getClass().getName(), entry.source()));
            } catch (RuntimeException e) {
                warnings.add("Plugin '" + id + "' failed to initialize: " + e);
                e.printStackTrace(System.err);
            }
        }
    }

    private void orderPlugin(String id, Map<String, DbPluginLoader.Loaded> byId,
                             List<DbPluginLoader.Loaded> ordered, Set<String> visiting, Set<String> visited) {
        if (id == null || visited.contains(id)) {
            return;
        }
        DbPluginLoader.Loaded entry = byId.get(id);
        if (entry == null || !visiting.add(id)) {
            return;
        }
        Map<String, String> reqs = null;
        try {
            reqs = entry.plugin().requiredPlugins();
        } catch (RuntimeException ignored) {
        }
        if (reqs != null) {
            for (String req : reqs.keySet()) {
                if (byId.containsKey(req)) {
                    orderPlugin(req, byId, ordered, visiting, visited);
                }
            }
        }
        visiting.remove(id);
        visited.add(id);
        ordered.add(entry);
    }

    private String checkRequirements(Map<String, String> reqs, Map<String, DbPluginLoader.Loaded> byId) {
        for (Map.Entry<String, String> req : reqs.entrySet()) {
            String reqId = req.getKey();
            if (reqId == null || reqId.isBlank()) {
                continue;
            }
            if (config.isPluginDisabled(reqId)) {
                return "required plugin '" + reqId + "' is disabled";
            }
            DbPluginLoader.Loaded dep = byId.get(reqId);
            if (dep == null) {
                return "missing required plugin '" + reqId + "'";
            }
            String minVersion = req.getValue();
            if (minVersion != null && !minVersion.isBlank()) {
                String actual;
                try {
                    actual = dep.plugin().version();
                } catch (RuntimeException e) {
                    actual = "";
                }
                if (compareVersions(actual, minVersion) < 0) {
                    return "requires plugin '" + reqId + "' >= " + minVersion + " (found " + actual + ")";
                }
            }
        }
        return null;
    }

    static int compareVersions(String a, String b) {
        String[] pa = a == null ? new String[0] : a.trim().split("[.\\-+_]");
        String[] pb = b == null ? new String[0] : b.trim().split("[.\\-+_]");
        int n = Math.max(pa.length, pb.length);
        for (int i = 0; i < n; i++) {
            String sa = i < pa.length ? pa[i] : "0";
            String sb = i < pb.length ? pb[i] : "0";
            int ia;
            int ib;
            try {
                ia = Integer.parseInt(sa);
            } catch (NumberFormatException e) {
                ia = 0;
            }
            try {
                ib = Integer.parseInt(sb);
            } catch (NumberFormatException e) {
                ib = 0;
            }
            if (ia != ib) {
                return Integer.compare(ia, ib);
            }
        }
        return 0;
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

    /** Disposes all plugins, clears the registry and reloads coordinates/configuration. */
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

    public ScheduledTaskService scheduler() {
        return scheduler;
    }

    public synchronized void close() {
        scheduler.close();
        driverManager.close();
        disposePlugins();
    }
}
