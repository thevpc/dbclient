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
import javax.crypto.SecretKey;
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
    private final SecretKey secretKey;
    private final Properties props = new Properties();

    public DbConfig() {
        this(DbPaths.configFile());
    }

    public DbConfig(Path file) {
        this.file = file;
        this.secretKey = DbSecretStore.keyFor(file == null ? null : file.resolveSibling(file.getFileName() + ".key"));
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
            case "light", "dark" -> v;
            default -> "system";
        };
    }

    public void theme(String value) {
        if (value == null || value.isBlank()) {
            set("ui.theme", "system");
        } else {
            String v = value.trim().toLowerCase(java.util.Locale.ROOT);
            set("ui.theme", switch (v) {
                case "light", "dark" -> v;
                default -> "system";
            });
        }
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
                    props.getProperty(prefix + "colorTag", "blue")
            ));
        }
        return out;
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
        return DbSecretStore.encrypt(secretKey, value);
    }

    private String decodePassword(String value) {
        return DbSecretStore.decrypt(secretKey, value);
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
}
