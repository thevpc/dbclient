package net.thevpc.dbclient.core.config;

import net.thevpc.dbclient.core.DbClientException;
import net.thevpc.dbclient.core.model.DbConnectionInfo;
import net.thevpc.nuts.elem.NArrayElementBuilder;
import net.thevpc.nuts.elem.NElement;
import net.thevpc.nuts.elem.NElementFormatter;
import net.thevpc.nuts.elem.NElementReader;
import net.thevpc.nuts.elem.NElementWriter;
import net.thevpc.nuts.elem.NObjectElementBuilder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Exports and imports saved connection profiles as JSON or TSON files. */
public final class ConnectionProfileService {
    public static final String FORMAT = "dbclient-connections";
    public static final int VERSION = 1;

    private ConnectionProfileService() {
    }

    public static void exportConnections(List<DbConnectionInfo> connections, Path target, boolean includePasswords)
            throws IOException {
        NArrayElementBuilder arr = NElement.ofArrayBuilder();
        if (connections != null) {
            for (DbConnectionInfo c : connections) {
                NObjectElementBuilder o = NElement.ofObjectBuilder()
                        .set("id", NElement.ofString(nullSafe(c.id())))
                        .set("name", NElement.ofString(nullSafe(c.name())))
                        .set("driverId", NElement.ofString(nullSafe(c.driverId())))
                        .set("url", NElement.ofString(nullSafe(c.url())))
                        .set("user", NElement.ofString(nullSafe(c.user())))
                        .set("password", NElement.ofString(includePasswords ? nullSafe(c.password()) : ""))
                        .set("autoCommit", NElement.ofBoolean(c.autoCommit()))
                        .set("readOnly", NElement.ofBoolean(c.readOnly()))
                        .set("colorTag", NElement.ofString(nullSafe(c.colorTag())))
                        .set("loginTimeoutSeconds", NElement.ofLong(c.loginTimeoutSeconds()))
                        .set("isolation", NElement.ofString(nullSafe(c.isolation())))
                        .set("extraProperties", NElement.ofString(nullSafe(c.extraProperties())))
                        .set("sshHost", NElement.ofString(nullSafe(c.sshHost())))
                        .set("sshPort", NElement.ofLong(c.sshPort()))
                        .set("sshUser", NElement.ofString(nullSafe(c.sshUser())))
                        .set("sshPassword", NElement.ofString(includePasswords ? nullSafe(c.sshPassword()) : ""))
                        .set("sshLocalPort", NElement.ofLong(c.sshLocalPort()))
                        .set("sshKeyPath", NElement.ofString(nullSafe(c.sshKeyPath())))
                        .set("sshKeyPassphrase", NElement.ofString(includePasswords ? nullSafe(c.sshKeyPassphrase()) : ""));
                arr.add(o.build());
            }
        }
        NObjectElementBuilder root = NElement.ofObjectBuilder()
                .set("format", NElement.ofString(FORMAT))
                .set("version", NElement.ofLong(VERSION))
                .set("connections", arr.build());
        boolean json = target.getFileName() != null
                && target.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".json");
        NElementWriter writer = json ? NElementWriter.ofJson() : NElementWriter.ofTson();
        String text = writer.formatter(NElementFormatter.ofPretty()).formatPlain(root.build());
        if (target.getParent() != null) {
            Files.createDirectories(target.getParent());
        }
        Files.writeString(target, text, StandardCharsets.UTF_8);
    }

    public static List<DbConnectionInfo> importConnections(Path source) throws IOException {
        String text = Files.readString(source, StandardCharsets.UTF_8);
        NElement root;
        boolean json = source.getFileName() != null
                && source.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".json");
        try {
            root = (json ? NElementReader.ofJson() : NElementReader.ofTson()).read(text);
        } catch (RuntimeException first) {
            try {
                root = (json ? NElementReader.ofTson() : NElementReader.ofJson()).read(text);
            } catch (RuntimeException second) {
                throw new DbClientException("Cannot parse connection profile file: " + first.getMessage(), first);
            }
        }
        NElement connectionsEl = objectChild(root, "connections");
        if (connectionsEl == null && root.isArray()) {
            connectionsEl = root;
        }
        List<DbConnectionInfo> out = new ArrayList<>();
        if (connectionsEl == null || !connectionsEl.isArray()) {
            throw new DbClientException("Connection profile file has no connections array");
        }
        for (NElement item : connectionsEl.asArray().get().children()) {
            if (!item.isObject()) {
                continue;
            }
            String url = stringField(item, "url");
            String name = stringField(item, "name");
            if (url.isBlank()) {
                continue;
            }
            if (name.isBlank()) {
                name = url;
            }
            String id = stringField(item, "id");
            if (id.isBlank()) {
                id = DbConnectionInfo.newId();
            }
            out.add(new DbConnectionInfo(
                    id, name, defaultString(stringField(item, "driverId"), "h2"), url,
                    stringField(item, "user"), stringField(item, "password"),
                    boolField(item, "autoCommit", true), boolField(item, "readOnly", false),
                    defaultString(stringField(item, "colorTag"), "blue"),
                    intField(item, "loginTimeoutSeconds", 0),
                    stringField(item, "isolation"),
                    stringField(item, "extraProperties"),
                    stringField(item, "sshHost"),
                    intField(item, "sshPort", 22),
                    stringField(item, "sshUser"),
                    stringField(item, "sshPassword"),
                    intField(item, "sshLocalPort", 0),
                    stringField(item, "sshKeyPath"),
                    stringField(item, "sshKeyPassphrase")));
        }
        return out;
    }

    /** Merges imported profiles into configuration; same id/name/url updates, id conflicts get a new id. */
    public static int importIntoConfig(DbConfig config, List<DbConnectionInfo> imported) {
        int count = 0;
        if (config == null || imported == null) {
            return 0;
        }
        for (DbConnectionInfo c : imported) {
            DbConnectionInfo existing = c.id() == null ? null : config.connection(c.id());
            DbConnectionInfo toSave = c;
            if (existing != null) {
                if (existing.name().equalsIgnoreCase(c.name()) && existing.url().equals(c.url())) {
                    toSave = c;
                } else {
                    toSave = c.withId(DbConnectionInfo.newId());
                }
            }
            config.saveConnection(toSave);
            count++;
        }
        return count;
    }

    private static NElement objectChild(NElement element, String name) {
        if (element == null || !element.isObject()) {
            return null;
        }
        return element.asObject().get().get(name).orNull();
    }

    private static String stringField(NElement obj, String name) {
        NElement e = objectChild(obj, name);
        if (e == null || e.isNull()) {
            return "";
        }
        return e.asStringValue().orElseGet(() -> e.toString());
    }

    private static boolean boolField(NElement obj, String name, boolean def) {
        NElement e = objectChild(obj, name);
        if (e == null || e.isNull()) {
            return def;
        }
        return e.asBooleanValue().orElseGet(() -> {
            String s = e.asStringValue().orElse("");
            return s.isBlank() ? def : Boolean.parseBoolean(s);
        });
    }

    private static int intField(NElement obj, String name, int def) {
        NElement e = objectChild(obj, name);
        if (e == null || e.isNull()) {
            return def;
        }
        try {
            if (e.isNumber()) {
                return e.asLongValue().orElse(Long.valueOf(def)).intValue();
            }
            String s = e.asStringValue().orElse("");
            return s.isBlank() ? def : Integer.parseInt(s.trim());
        } catch (RuntimeException ex) {
            return def;
        }
    }

    private static String nullSafe(String s) {
        return s == null ? "" : s;
    }

    private static String defaultString(String value, String def) {
        return value == null || value.isBlank() ? def : value;
    }
}
