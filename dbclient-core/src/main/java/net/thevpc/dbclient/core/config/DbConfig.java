package net.thevpc.dbclient.core.config;

import net.thevpc.dbclient.core.DbPaths;
import net.thevpc.dbclient.core.model.DbConnectionInfo;
import net.thevpc.dbclient.core.model.DbQueryHistoryEntry;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;

/**
 * Small persistent preference store ({@code ~/.dbclient/dbclient.properties}).
 * Writes are flushed immediately using an atomic replace so a crash never loses connections.
 */
public final class DbConfig {
    public static final int MAX_HISTORY = 100;
    private final Path file;
    private final Path secretKeyFile;
    private final Properties props = new Properties();

    public DbConfig() {
        this(DbPaths.configFile());
    }

    public DbConfig(Path file) {
        this.file = file;
        this.secretKeyFile = file == null ? null : file.resolveSibling(file.getFileName() + ".key");
        if (file != null && Files.isRegularFile(file)) {
            try (InputStream in = Files.newInputStream(file)) {
                props.load(in);
            } catch (IOException ignored) {
                // a broken preference file must never prevent startup
            }
        }
    }

    public synchronized String get(String key, String def) {
        String v = props.getProperty(key);
        return v == null ? def : v;
    }

    public synchronized void set(String key, String value) {
        if (value == null) {
            props.remove(key);
        } else {
            props.setProperty(key, value);
        }
        save();
    }

    public synchronized int getInt(String key, int def) {
        try {
            String v = props.getProperty(key);
            return v == null ? def : Integer.parseInt(v.trim());
        } catch (RuntimeException e) {
            return def;
        }
    }

    public synchronized void setInt(String key, int value) {
        set(key, Integer.toString(value));
    }

    public synchronized boolean getBoolean(String key, boolean def) {
        String v = props.getProperty(key);
        return v == null ? def : Boolean.parseBoolean(v.trim());
    }

    public synchronized void setBoolean(String key, boolean value) {
        set(key, Boolean.toString(value));
    }

    public void save() {
        if (file == null) {
            return;
        }
        Properties snapshot;
        synchronized (this) {
            snapshot = new Properties();
            snapshot.putAll(props);
        }
        try {
            if (file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp." + ProcessHandle.current().pid()
                    + "." + Thread.currentThread().threadId());
            try (OutputStream out = Files.newOutputStream(tmp)) {
                snapshot.store(out, "dbclient preferences");
            }
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ignored) {
            // preferences are best effort
        }
    }

    // ── UI preferences ────────────────────────────────────────────────────

    public String theme() {
        String v = get("ui.theme", "system").trim().toLowerCase(java.util.Locale.ROOT);
        return switch (v) {
            case "light", "dark", "contrast" -> v;
            default -> "system";
        };
    }

    public void theme(String value) {
        if (value == null || value.isBlank()) {
            set("ui.theme", "system");
        } else {
            String v = value.trim().toLowerCase(java.util.Locale.ROOT);
            set("ui.theme", switch (v) {
                case "light", "dark", "contrast" -> v;
                default -> "system";
            });
        }
    }

    public String resultLayout() {
        String v = get("ui.resultLayout", "bottom").trim().toLowerCase(java.util.Locale.ROOT);
        return switch (v) {
            case "right", "tabs" -> v;
            default -> "bottom";
        };
    }

    public void resultLayout(String value) {
        String v = value == null ? "bottom" : value.trim().toLowerCase(java.util.Locale.ROOT);
        set("ui.resultLayout", switch (v) {
            case "right", "tabs" -> v;
            default -> "bottom";
        });
    }

    public String locale() {
        String v = get("ui.locale", "en").trim().toLowerCase(java.util.Locale.ROOT);
        if (v.startsWith("fr")) return "fr";
        if (v.startsWith("de")) return "de";
        if (v.startsWith("nl")) return "nl";
        if (v.startsWith("ar")) return "ar";
        return "en";
    }

    public void locale(String value) {
        String v = value == null ? "en" : value.trim().toLowerCase(java.util.Locale.ROOT);
        if (v.startsWith("fr")) v = "fr";
        else if (v.startsWith("de")) v = "de";
        else if (v.startsWith("nl")) v = "nl";
        else if (v.startsWith("ar")) v = "ar";
        else v = "en";
        set("ui.locale", v);
    }

    public float uiScale() {
        try {
            return Float.parseFloat(get("ui.scale", "0").trim());
        } catch (RuntimeException e) {
            return 0f;
        }
    }

    public void uiScale(float value) {
        set("ui.scale", value <= 0 ? "0" : String.format(java.util.Locale.ROOT, "%.2f", Math.max(0.75f, Math.min(3f, value))));
    }

    public boolean connectionPooling() {
        return getBoolean("connections.pooling", false);
    }

    public void connectionPooling(boolean value) {
        setBoolean("connections.pooling", value);
    }

    public int connectionPoolSize() {
        return clamp(getInt("connections.poolSize", 4), 1, 64);
    }

    public void connectionPoolSize(int value) {
        setInt("connections.poolSize", clamp(value, 1, 64));
    }

    public int editorFontSize() {
        return clamp(getInt("editor.fontSize", 13), 9, 36);
    }

    public void editorFontSize(int value) {
        setInt("editor.fontSize", clamp(value, 9, 36));
    }

    public int editorTabSize() {
        return clamp(getInt("editor.tabSize", 4), 1, 16);
    }

    public void editorTabSize(int value) {
        setInt("editor.tabSize", clamp(value, 1, 16));
    }

    public boolean editorLineWrap() {
        return getBoolean("editor.lineWrap", false);
    }

    public void editorLineWrap(boolean value) {
        setBoolean("editor.lineWrap", value);
    }

    public boolean sidebarVisible() {
        return getBoolean("ui.sidebarVisible", true);
    }

    public void sidebarVisible(boolean value) {
        setBoolean("ui.sidebarVisible", value);
    }

    public int sidebarWidth() {
        return clamp(getInt("ui.sidebarWidth", 290), 200, 700);
    }

    public void sidebarWidth(int value) {
        setInt("ui.sidebarWidth", clamp(value, 200, 700));
    }

    public int maxRows() {
        return clamp(getInt("query.maxRows", 1000), 10, 1_000_000);
    }

    public void maxRows(int value) {
        setInt("query.maxRows", clamp(value, 10, 1_000_000));
    }

    public int queryTimeoutSeconds() {
        return clamp(getInt("query.timeoutSeconds", 60), 0, 3600);
    }

    public void queryTimeoutSeconds(int value) {
        setInt("query.timeoutSeconds", clamp(value, 0, 3600));
    }

    public boolean restoreConnections() {
        return getBoolean("ui.restoreConnections", true);
    }

    public void restoreConnections(boolean value) {
        setBoolean("ui.restoreConnections", value);
    }

    public synchronized List<String> openConnectionIds() {
        List<String> out = new ArrayList<>();
        for (String s : props.getProperty("workspace.openConnections", "").split("[,;\\n]+")) {
            if (!s.isBlank()) {
                out.add(s.trim());
            }
        }
        return out;
    }

    public synchronized void saveOpenConnectionIds(List<String> ids) {
        props.setProperty("workspace.openConnections", ids == null ? "" : String.join(",", ids));
        save();
    }

    public boolean confirmDestructive() {
        return getBoolean("security.confirmDestructive", true);
    }

    public void confirmDestructive(boolean value) {
        setBoolean("security.confirmDestructive", value);
    }

    public boolean restoreTabs() {
        return getBoolean("ui.restoreTabs", true);
    }

    public void restoreTabs(boolean value) {
        setBoolean("ui.restoreTabs", value);
    }

    public record OpenTab(String title, String sql, String filePath, String connectionId) {
    }

    public synchronized void saveOpenTabs(List<OpenTab> tabs) {
        for (String key : new ArrayList<>(props.stringPropertyNames())) {
            if (key.startsWith("workspace.tab.")) {
                props.remove(key);
            }
        }
        List<OpenTab> list = tabs == null ? List.of() : tabs;
        props.setProperty("workspace.tab.count", Integer.toString(list.size()));
        for (int i = 0; i < list.size(); i++) {
            OpenTab t = list.get(i);
            String p = "workspace.tab." + i + ".";
            props.setProperty(p + "title", encodeString(t.title()));
            props.setProperty(p + "sql", encodeString(t.sql()));
            props.setProperty(p + "path", encodeString(t.filePath()));
            props.setProperty(p + "connection", encodeString(t.connectionId()));
        }
        save();
    }

    public synchronized List<OpenTab> loadOpenTabs() {
        int count = getInt("workspace.tab.count", 0);
        List<OpenTab> out = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String p = "workspace.tab." + i + ".";
            if (!props.containsKey(p + "sql") && !props.containsKey(p + "title")) {
                continue;
            }
            out.add(new OpenTab(
                    decodeString(props.getProperty(p + "title", "")),
                    decodeString(props.getProperty(p + "sql", "")),
                    decodeString(props.getProperty(p + "path", "")),
                    decodeString(props.getProperty(p + "connection", ""))
            ));
        }
        return out;
    }


    public record ScheduledTask(String id, String name, String connectionId, String sql,
                                int intervalSeconds, boolean enabled) {
    }

    public synchronized List<ScheduledTask> scheduledTasks() {
        int count = getInt("schedule.count", 0);
        List<ScheduledTask> out = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String p = "schedule." + i + ".";
            String id = decodeString(props.getProperty(p + "id", ""));
            String sql = decodeString(props.getProperty(p + "sql", ""));
            if (id.isBlank() && sql.isBlank()) {
                continue;
            }
            int interval = getInt(p + "interval", 60);
            out.add(new ScheduledTask(
                    id.isBlank() ? "task-" + (i + 1) : id,
                    decodeString(props.getProperty(p + "name", "")),
                    decodeString(props.getProperty(p + "connection", "")),
                    sql,
                    Math.max(1, interval),
                    Boolean.parseBoolean(props.getProperty(p + "enabled", "true"))));
        }
        return out;
    }

    public synchronized void saveScheduledTasks(List<ScheduledTask> tasks) {
        for (String key : new ArrayList<>(props.stringPropertyNames())) {
            if (key.startsWith("schedule.")) {
                props.remove(key);
            }
        }
        List<ScheduledTask> list = tasks == null ? List.of() : tasks;
        props.setProperty("schedule.count", Integer.toString(list.size()));
        for (int i = 0; i < list.size(); i++) {
            ScheduledTask t = list.get(i);
            String p = "schedule." + i + ".";
            props.setProperty(p + "id", encodeString(t.id() == null ? "" : t.id()));
            props.setProperty(p + "name", encodeString(t.name() == null ? "" : t.name()));
            props.setProperty(p + "connection", encodeString(t.connectionId() == null ? "" : t.connectionId()));
            props.setProperty(p + "sql", encodeString(t.sql() == null ? "" : t.sql()));
            props.setProperty(p + "interval", Integer.toString(Math.max(1, t.intervalSeconds())));
            props.setProperty(p + "enabled", Boolean.toString(t.enabled()));
        }
        save();
    }

    public synchronized void saveScheduledTask(ScheduledTask task) {
        if (task == null) {
            return;
        }
        List<ScheduledTask> list = new ArrayList<>(scheduledTasks());
        boolean replaced = false;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id().equals(task.id())) {
                list.set(i, task);
                replaced = true;
                break;
            }
        }
        if (!replaced) {
            list.add(task);
        }
        saveScheduledTasks(list);
    }

    public synchronized void removeScheduledTask(String id) {
        List<ScheduledTask> list = new ArrayList<>(scheduledTasks());
        list.removeIf(t -> t.id().equals(id));
        saveScheduledTasks(list);
    }

    public String windowState() {
        return get("ui.windowState", "");
    }

    public void windowState(String value) {
        set("ui.windowState", value == null ? "" : value);
    }

    public String lastConnectionId() {
        return get("connections.last", "");
    }

    public void lastConnectionId(String id) {
        set("connections.last", id == null ? "" : id);
    }

    public String lastDirectory() {
        return get("ui.lastDirectory", System.getProperty("user.home", "."));
    }

    public void lastDirectory(String value) {
        if (value != null && !value.isBlank()) {
            set("ui.lastDirectory", value);
        }
    }

    public synchronized List<String> recentFilters() {
        List<String> out = new ArrayList<>();
        for (String encoded : props.getProperty("filters.recent", "").split("\n")) {
            if (!encoded.isBlank()) {
                String f = decodeString(encoded);
                if (!f.isEmpty() && !out.contains(f)) {
                    out.add(f);
                }
            }
        }
        return out;
    }

    public synchronized void addRecentFilter(String filter) {
        if (filter == null || filter.isBlank()) {
            return;
        }
        String f = filter.trim();
        List<String> list = new ArrayList<>(recentFilters());
        list.remove(f);
        list.add(0, f);
        if (list.size() > 15) {
            list = new ArrayList<>(list.subList(0, 15));
        }
        List<String> encoded = new ArrayList<>();
        for (String item : list) {
            encoded.add(encodeString(item));
        }
        props.setProperty("filters.recent", String.join("\n", encoded));
        save();
    }


    public record FilterPreset(String name, String filter) {
    }

    public synchronized List<FilterPreset> filterPresets() {
        int count = getInt("filterpresets.count", 0);
        List<FilterPreset> out = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String p = "filterpresets." + i + ".";
            String name = decodeString(props.getProperty(p + "name", ""));
            String filter = decodeString(props.getProperty(p + "filter", ""));
            if (!name.isBlank() && !filter.isBlank()) {
                out.add(new FilterPreset(name, filter));
            }
        }
        return out;
    }

    public synchronized void addFilterPreset(String name, String filter) {
        if (name == null || name.isBlank() || filter == null || filter.isBlank()) {
            return;
        }
        List<FilterPreset> list = new ArrayList<>();
        String cleanName = name.trim();
        String cleanFilter = filter.trim();
        boolean replaced = false;
        for (FilterPreset existing : filterPresets()) {
            if (existing.name().equalsIgnoreCase(cleanName)) {
                if (!replaced) {
                    list.add(new FilterPreset(cleanName, cleanFilter));
                    replaced = true;
                }
            } else {
                list.add(existing);
            }
        }
        if (!replaced) {
            list.add(new FilterPreset(cleanName, cleanFilter));
        }
        writeFilterPresets(list);
    }

    public synchronized void removeFilterPreset(String name) {
        if (name == null) {
            return;
        }
        List<FilterPreset> list = new ArrayList<>();
        for (FilterPreset existing : filterPresets()) {
            if (!existing.name().equalsIgnoreCase(name.trim())) {
                list.add(existing);
            }
        }
        writeFilterPresets(list);
    }

    private void writeFilterPresets(List<FilterPreset> presets) {
        for (String key : new ArrayList<>(props.stringPropertyNames())) {
            if (key.startsWith("filterpresets.")) {
                props.remove(key);
            }
        }
        props.setProperty("filterpresets.count", Integer.toString(presets.size()));
        for (int i = 0; i < presets.size(); i++) {
            FilterPreset p = presets.get(i);
            String prefix = "filterpresets." + i + ".";
            props.setProperty(prefix + "name", encodeString(p.name()));
            props.setProperty(prefix + "filter", encodeString(p.filter()));
        }
        save();
    }

    public synchronized void clearRecentFilters() {
        props.remove("filters.recent");
        save();
    }

    public record SqlBookmark(String name, String sql) {
    }

    public synchronized List<SqlBookmark> sqlBookmarks() {
        int count = getInt("sqlbookmarks.count", 0);
        List<SqlBookmark> out = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String name = decodeString(props.getProperty("sqlbookmarks." + i + ".name", ""));
            String sql = decodeString(props.getProperty("sqlbookmarks." + i + ".sql", ""));
            if (!name.isBlank() && !sql.isBlank()) {
                out.add(new SqlBookmark(name, sql));
            }
        }
        return out;
    }

    public synchronized void addSqlBookmark(String name, String sql) {
        if (name == null || name.isBlank() || sql == null || sql.isBlank()) {
            return;
        }
        List<SqlBookmark> list = new ArrayList<>();
        list.add(new SqlBookmark(name.trim(), sql));
        for (SqlBookmark b : sqlBookmarks()) {
            if (!b.name().equalsIgnoreCase(name.trim())) {
                list.add(b);
            }
        }
        List<String> keys = new ArrayList<>(props.stringPropertyNames());
        for (String key : keys) {
            if (key.startsWith("sqlbookmarks.")) {
                props.remove(key);
            }
        }
        props.setProperty("sqlbookmarks.count", Integer.toString(list.size()));
        for (int i = 0; i < list.size(); i++) {
            props.setProperty("sqlbookmarks." + i + ".name", encodeString(list.get(i).name()));
            props.setProperty("sqlbookmarks." + i + ".sql", encodeString(list.get(i).sql()));
        }
        save();
    }

    public synchronized void removeSqlBookmark(String name) {
        if (name == null) {
            return;
        }
        List<SqlBookmark> list = new ArrayList<>();
        for (SqlBookmark b : sqlBookmarks()) {
            if (!b.name().equalsIgnoreCase(name)) {
                list.add(b);
            }
        }
        List<String> keys = new ArrayList<>(props.stringPropertyNames());
        for (String key : keys) {
            if (key.startsWith("sqlbookmarks.")) {
                props.remove(key);
            }
        }
        props.setProperty("sqlbookmarks.count", Integer.toString(list.size()));
        for (int i = 0; i < list.size(); i++) {
            props.setProperty("sqlbookmarks." + i + ".name", encodeString(list.get(i).name()));
            props.setProperty("sqlbookmarks." + i + ".sql", encodeString(list.get(i).sql()));
        }
        save();
    }

    public synchronized List<String> recentFiles() {
        List<String> out = new ArrayList<>();
        String raw = props.getProperty("recentFiles", "");
        for (String line : raw.split("\\n")) {
            String f = line.trim();
            if (!f.isEmpty() && !out.contains(f)) {
                out.add(f);
            }
        }
        return out;
    }

    public synchronized void addRecentFile(String path) {
        if (path == null || path.isBlank()) {
            return;
        }
        List<String> list = new ArrayList<>(recentFiles());
        String p = path.trim();
        list.remove(p);
        list.add(0, p);
        if (list.size() > 12) {
            list = new ArrayList<>(list.subList(0, 12));
        }
        props.setProperty("recentFiles", String.join("\n", list));
        save();
    }

    public synchronized void clearRecentFiles() {
        props.remove("recentFiles");
        save();
    }

    // ── saved connections ────────────────────────────────────────────────

    public synchronized List<DbConnectionInfo> connections() {
        List<DbConnectionInfo> out = new ArrayList<>();
        for (String id : splitIds(props.getProperty("connections.ids", ""))) {
            String prefix = "connection." + id + ".";
            if (props.getProperty(prefix + "url") == null) {
                continue;
            }
            out.add(new DbConnectionInfo(
                    id,
                    props.getProperty(prefix + "name", id),
                    props.getProperty(prefix + "driver", "h2"),
                    props.getProperty(prefix + "url", ""),
                    props.getProperty(prefix + "user", ""),
                    decodePassword(props.getProperty(prefix + "password", "")),
                    Boolean.parseBoolean(props.getProperty(prefix + "autoCommit", "true")),
                    Boolean.parseBoolean(props.getProperty(prefix + "readOnly", "false")),
                    props.getProperty(prefix + "colorTag", "blue"),
                    parseInt(props.getProperty(prefix + "loginTimeout", "0"), 0),
                    props.getProperty(prefix + "isolation", ""),
                    decodeString(props.getProperty(prefix + "extraProperties", "")),
                    props.getProperty(prefix + "sshHost", ""),
                    parseInt(props.getProperty(prefix + "sshPort", "22"), 22),
                    props.getProperty(prefix + "sshUser", ""),
                    decryptSshPassword(props.getProperty(prefix + "sshPassword", "")),
                    parseInt(props.getProperty(prefix + "sshLocalPort", "0"), 0),
                    props.getProperty(prefix + "sshKeyPath", ""),
                    decryptSshPassword(props.getProperty(prefix + "sshKeyPassphrase", ""))
            ));
        }
        return out;
    }

    public synchronized String connectionGroup(String id) {
        return id == null ? "" : props.getProperty("connection." + id + ".group", "");
    }

    public synchronized void setConnectionGroup(String id, String group) {
        if (id == null) {
            return;
        }
        String prefix = "connection." + id + ".";
        if (group == null || group.isBlank()) {
            props.remove(prefix + "group");
        } else {
            props.setProperty(prefix + "group", group.trim());
        }
        save();
    }

    public synchronized DbConnectionInfo connection(String id) {
        if (id == null) {
            return null;
        }
        for (DbConnectionInfo c : connections()) {
            if (id.equals(c.id())) {
                return c;
            }
        }
        return null;
    }

    public synchronized void saveConnection(DbConnectionInfo info) {
        if (info == null) {
            return;
        }
        Set<String> ids = new LinkedHashSet<>(splitIds(props.getProperty("connections.ids", "")));
        ids.add(info.id());
        props.setProperty("connections.ids", String.join(",", ids));
        String prefix = "connection." + info.id() + ".";
        props.setProperty(prefix + "name", info.name());
        props.setProperty(prefix + "driver", info.driverId());
        props.setProperty(prefix + "url", info.url());
        props.setProperty(prefix + "user", info.user());
        props.setProperty(prefix + "password", encodePassword(info.password()));
        props.setProperty(prefix + "autoCommit", Boolean.toString(info.autoCommit()));
        props.setProperty(prefix + "readOnly", Boolean.toString(info.readOnly()));
        props.setProperty(prefix + "colorTag", info.colorTag());
        props.setProperty(prefix + "loginTimeout", Integer.toString(info.loginTimeoutSeconds()));
        props.setProperty(prefix + "isolation", info.isolation());
        props.setProperty(prefix + "extraProperties", encodeString(info.extraProperties()));
        props.setProperty(prefix + "sshHost", info.sshHost());
        props.setProperty(prefix + "sshPort", Integer.toString(info.sshPort()));
        props.setProperty(prefix + "sshUser", info.sshUser());
        props.setProperty(prefix + "sshPassword", encryptSshPassword(info.sshPassword()));
        props.setProperty(prefix + "sshLocalPort", Integer.toString(info.sshLocalPort()));
        props.setProperty(prefix + "sshKeyPath", info.sshKeyPath());
        props.setProperty(prefix + "sshKeyPassphrase", encryptSshPassword(info.sshKeyPassphrase()));
        save();
    }

    public synchronized void deleteConnection(String id) {
        if (id == null) {
            return;
        }
        Set<String> ids = new LinkedHashSet<>(splitIds(props.getProperty("connections.ids", "")));
        if (ids.remove(id)) {
            props.setProperty("connections.ids", String.join(",", ids));
            String prefix = "connection." + id + ".";
            props.keySet().removeIf(k -> k.toString().startsWith(prefix));
        }
        if (id.equals(props.getProperty("connections.last"))) {
            props.remove("connections.last");
        }
        save();
    }

    // ── query history ────────────────────────────────────────────────────

    public synchronized List<DbQueryHistoryEntry> history() {
        int count = getInt("history.count", 0);
        List<DbQueryHistoryEntry> out = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String p = "history." + i + ".";
            String sql = decodeString(props.getProperty(p + "sql", ""));
            if (sql.isEmpty() && props.getProperty(p + "sql") == null) {
                continue;
            }
            String conn = props.getProperty(p + "connection", "");
            long ts;
            try {
                ts = Long.parseLong(props.getProperty(p + "timestamp", "0"));
            } catch (NumberFormatException e) {
                ts = 0;
            }
            long dur;
            try {
                dur = Long.parseLong(props.getProperty(p + "duration", "0"));
            } catch (NumberFormatException e) {
                dur = 0;
            }
            boolean ok = Boolean.parseBoolean(props.getProperty(p + "success", "true"));
            out.add(new DbQueryHistoryEntry(conn, sql, Instant.ofEpochMilli(ts), dur, ok));
        }
        return out;
    }

    public synchronized void addHistory(DbQueryHistoryEntry entry) {
        if (entry == null || entry.sql() == null || entry.sql().isBlank()) {
            return;
        }
        List<DbQueryHistoryEntry> list = new ArrayList<>();
        list.add(entry);
        list.addAll(history());
        if (list.size() > MAX_HISTORY) {
            list = new ArrayList<>(list.subList(0, MAX_HISTORY));
        }
        writeHistory(list);
        save();
    }

    public synchronized void removeHistoryEntry(DbQueryHistoryEntry entry) {
        if (entry == null) {
            return;
        }
        List<DbQueryHistoryEntry> list = new ArrayList<>(history());
        boolean removed = list.removeIf(e -> java.util.Objects.equals(e.sql(), entry.sql())
                && java.util.Objects.equals(e.connectionName(), entry.connectionName())
                && java.util.Objects.equals(e.timestamp(), entry.timestamp()));
        if (removed) {
            writeHistory(list);
            save();
        }
    }

    public synchronized void clearHistory() {
        for (String key : new ArrayList<>(props.stringPropertyNames())) {
            if (key.startsWith("history.")) {
                props.remove(key);
            }
        }
        props.setProperty("history.count", "0");
        save();
    }

    private void writeHistory(List<DbQueryHistoryEntry> list) {
        for (String key : new ArrayList<>(props.stringPropertyNames())) {
            if (key.startsWith("history.")) {
                props.remove(key);
            }
        }
        props.setProperty("history.count", Integer.toString(list.size()));
        for (int i = 0; i < list.size(); i++) {
            DbQueryHistoryEntry e = list.get(i);
            String p = "history." + i + ".";
            props.setProperty(p + "connection", e.connectionName() == null ? "" : e.connectionName());
            props.setProperty(p + "sql", encodeString(e.sql()));
            props.setProperty(p + "timestamp", Long.toString(e.timestamp() == null ? 0 : e.timestamp().toEpochMilli()));
            props.setProperty(p + "duration", Long.toString(e.durationMs()));
            props.setProperty(p + "success", Boolean.toString(e.success()));
        }
    }

    // ── plugin coordinates ───────────────────────────────────────────────

    public String pluginCatalogSource() {
        return get("plugins.catalog", "");
    }

    public void pluginCatalogSource(String value) {
        set("plugins.catalog", value == null ? "" : value.trim());
    }

    public String pluginCoordinatesRaw() {
        return get("plugins", "");
    }

    public List<String> pluginCoordinates() {
        return splitCoordinates(pluginCoordinatesRaw());
    }

    public void pluginCoordinates(List<String> coordinates) {
        set("plugins", String.join(",", cleanCoordinates(coordinates)));
    }

    public synchronized void addPluginCoordinate(String coordinate) {
        if (coordinate == null || coordinate.isBlank()) {
            return;
        }
        List<String> list = new ArrayList<>(pluginCoordinates());
        String c = coordinate.trim();
        if (!list.contains(c)) {
            list.add(c);
        }
        set("plugins", String.join(",", list));
    }

    public synchronized void removePluginCoordinate(String coordinate) {
        List<String> list = new ArrayList<>(pluginCoordinates());
        list.removeIf(c -> c.equals(coordinate));
        set("plugins", String.join(",", list));
    }

    public synchronized List<String> disabledPlugins() {
        List<String> out = new ArrayList<>();
        for (String s : props.getProperty("plugins.disabled", "").split("[,;\\n\\r]+")) {
            if (!s.isBlank() && !out.contains(s.trim())) {
                out.add(s.trim());
            }
        }
        return out;
    }

    public synchronized boolean isPluginDisabled(String id) {
        return id != null && disabledPlugins().contains(id);
    }

    public synchronized void setDisabledPlugins(List<String> ids) {
        LinkedHashSet<String> set = new LinkedHashSet<>();
        if (ids != null) {
            for (String id : ids) {
                if (id != null && !id.isBlank()) {
                    set.add(id.trim());
                }
            }
        }
        props.setProperty("plugins.disabled", String.join(",", set));
        save();
    }

    public synchronized void addDisabledPlugin(String id) {
        if (id == null || id.isBlank()) {
            return;
        }
        List<String> list = new ArrayList<>(disabledPlugins());
        if (!list.contains(id.trim())) {
            list.add(id.trim());
        }
        setDisabledPlugins(list);
    }

    public synchronized void removeDisabledPlugin(String id) {
        List<String> list = new ArrayList<>(disabledPlugins());
        list.remove(id);
        setDisabledPlugins(list);
    }

    public static List<String> splitCoordinates(String raw) {
        List<String> out = new ArrayList<>();
        if (raw != null) {
            for (String s : raw.split("[,;\\n\\r]+")) {
                if (!s.isBlank()) {
                    out.add(s.trim());
                }
            }
        }
        return out;
    }

    private static List<String> cleanCoordinates(List<String> coordinates) {
        List<String> out = new ArrayList<>();
        if (coordinates != null) {
            for (String c : coordinates) {
                if (c != null && !c.isBlank() && !out.contains(c.trim())) {
                    out.add(c.trim());
                }
            }
        }
        return out;
    }

    private static List<String> splitIds(String raw) {
        List<String> out = new ArrayList<>();
        if (raw != null) {
            for (String s : raw.split("[,;\\n]+")) {
                if (!s.isBlank()) {
                    out.add(s.trim());
                }
            }
        }
        return out;
    }

    private String encodePassword(String value) {
        return DbSecretStore.encrypt(secretKeyFile, value);
    }

    private String decodePassword(String value) {
        return DbSecretStore.decrypt(secretKeyFile, value);
    }

    private String encryptSshPassword(String value) {
        return DbSecretStore.encrypt(secretKeyFile, value);
    }

    private String decryptSshPassword(String value) {
        return DbSecretStore.decrypt(secretKeyFile, value);
    }

    private static String encodeString(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        return Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    private static String decodeString(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        try {
            return new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return value;
        }
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    private static int parseInt(String value, int def) {
        try {
            return value == null ? def : Integer.parseInt(value.trim());
        } catch (RuntimeException e) {
            return def;
        }
    }
}
