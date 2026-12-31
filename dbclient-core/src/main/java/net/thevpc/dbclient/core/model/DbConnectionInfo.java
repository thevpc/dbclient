package net.thevpc.dbclient.core.model;

import java.util.Objects;
import java.util.UUID;

/** Immutable description of a saved JDBC connection. */
public record DbConnectionInfo(
        String id,
        String name,
        String driverId,
        String url,
        String user,
        String password,
        boolean autoCommit,
        boolean readOnly,
        String colorTag
) {
    public DbConnectionInfo {
        id = blankToNull(id);
        if (id == null) {
            id = newId();
        }
        name = firstNonBlank(name, url, driverId, "Connection");
        driverId = firstNonBlank(driverId, "h2");
        url = url == null ? "" : url.trim();
        user = user == null ? "" : user.trim();
        password = password == null ? "" : password;
        colorTag = firstNonBlank(colorTag, "blue");
    }

    public static String newId() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    public DbConnectionInfo withName(String value) {
        return new DbConnectionInfo(id, value, driverId, url, user, password, autoCommit, readOnly, colorTag);
    }

    public DbConnectionInfo withDriverId(String value) {
        return new DbConnectionInfo(id, name, value, url, user, password, autoCommit, readOnly, colorTag);
    }

    public DbConnectionInfo withUrl(String value) {
        return new DbConnectionInfo(id, name, driverId, value, user, password, autoCommit, readOnly, colorTag);
    }

    public DbConnectionInfo withUser(String value) {
        return new DbConnectionInfo(id, name, driverId, url, value, password, autoCommit, readOnly, colorTag);
    }

    public DbConnectionInfo withPassword(String value) {
        return new DbConnectionInfo(id, name, driverId, url, user, value, autoCommit, readOnly, colorTag);
    }

    public DbConnectionInfo withAutoCommit(boolean value) {
        return new DbConnectionInfo(id, name, driverId, url, user, password, value, readOnly, colorTag);
    }

    public DbConnectionInfo withReadOnly(boolean value) {
        return new DbConnectionInfo(id, name, driverId, url, user, password, autoCommit, value, colorTag);
    }

    public DbConnectionInfo withColorTag(String value) {
        return new DbConnectionInfo(id, name, driverId, url, user, password, autoCommit, readOnly, value);
    }

    public DbConnectionInfo withId(String value) {
        return new DbConnectionInfo(value, name, driverId, url, user, password, autoCommit, readOnly, colorTag);
    }

    @Override
    public String toString() {
        return name;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v.trim();
            }
        }
        return "";
    }
}
