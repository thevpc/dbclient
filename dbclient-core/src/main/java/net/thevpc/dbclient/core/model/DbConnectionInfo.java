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
        String colorTag,
        int loginTimeoutSeconds,
        String isolation,
        String extraProperties,
        String sshHost,
        int sshPort,
        String sshUser,
        String sshPassword,
        int sshLocalPort,
        String sshKeyPath,
        String sshKeyPassphrase
) {
    public DbConnectionInfo(String id, String name, String driverId, String url, String user,
                            String password, boolean autoCommit, boolean readOnly, String colorTag) {
        this(id, name, driverId, url, user, password, autoCommit, readOnly, colorTag, 0, "", "",
                "", 22, "", "", 0, "", "");
    }

    public DbConnectionInfo(String id, String name, String driverId, String url, String user,
                            String password, boolean autoCommit, boolean readOnly, String colorTag,
                            int loginTimeoutSeconds, String isolation, String extraProperties) {
        this(id, name, driverId, url, user, password, autoCommit, readOnly, colorTag,
                loginTimeoutSeconds, isolation, extraProperties, "", 22, "", "", 0, "", "");
    }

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
        loginTimeoutSeconds = Math.max(0, loginTimeoutSeconds);
        isolation = isolation == null ? "" : isolation.trim();
        extraProperties = extraProperties == null ? "" : extraProperties.trim();
        sshHost = sshHost == null ? "" : sshHost.trim();
        sshPort = sshPort <= 0 ? 22 : sshPort;
        sshUser = sshUser == null ? "" : sshUser.trim();
        sshPassword = sshPassword == null ? "" : sshPassword;
        sshLocalPort = Math.max(0, sshLocalPort);
        sshKeyPath = sshKeyPath == null ? "" : sshKeyPath.trim();
        sshKeyPassphrase = sshKeyPassphrase == null ? "" : sshKeyPassphrase;
    }

    public boolean sshEnabled() {
        return !sshHost.isBlank();
    }

    /** UI label that makes SSH-tunneled connections visually distinct from local/direct ones. */
    public String displayLabel() {
        return name + (sshEnabled() ? "  [SSH " + sshHost + "]" : "");
    }

    public String routeLabel() {
        return sshEnabled() ? "SSH via " + sshHost : "local/direct";
    }

    public static String newId() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    public DbConnectionInfo withName(String value) {
        return new DbConnectionInfo(id, value, driverId, url, user, password, autoCommit, readOnly, colorTag, loginTimeoutSeconds, isolation, extraProperties, sshHost, sshPort, sshUser, sshPassword, sshLocalPort, sshKeyPath, sshKeyPassphrase);
    }

    public DbConnectionInfo withDriverId(String value) {
        return new DbConnectionInfo(id, name, value, url, user, password, autoCommit, readOnly, colorTag, loginTimeoutSeconds, isolation, extraProperties, sshHost, sshPort, sshUser, sshPassword, sshLocalPort, sshKeyPath, sshKeyPassphrase);
    }

    public DbConnectionInfo withUrl(String value) {
        return new DbConnectionInfo(id, name, driverId, value, user, password, autoCommit, readOnly, colorTag, loginTimeoutSeconds, isolation, extraProperties, sshHost, sshPort, sshUser, sshPassword, sshLocalPort, sshKeyPath, sshKeyPassphrase);
    }

    public DbConnectionInfo withUser(String value) {
        return new DbConnectionInfo(id, name, driverId, url, value, password, autoCommit, readOnly, colorTag, loginTimeoutSeconds, isolation, extraProperties, sshHost, sshPort, sshUser, sshPassword, sshLocalPort, sshKeyPath, sshKeyPassphrase);
    }

    public DbConnectionInfo withPassword(String value) {
        return new DbConnectionInfo(id, name, driverId, url, user, value, autoCommit, readOnly, colorTag, loginTimeoutSeconds, isolation, extraProperties, sshHost, sshPort, sshUser, sshPassword, sshLocalPort, sshKeyPath, sshKeyPassphrase);
    }

    public DbConnectionInfo withAutoCommit(boolean value) {
        return new DbConnectionInfo(id, name, driverId, url, user, password, value, readOnly, colorTag, loginTimeoutSeconds, isolation, extraProperties, sshHost, sshPort, sshUser, sshPassword, sshLocalPort, sshKeyPath, sshKeyPassphrase);
    }

    public DbConnectionInfo withReadOnly(boolean value) {
        return new DbConnectionInfo(id, name, driverId, url, user, password, autoCommit, value, colorTag, loginTimeoutSeconds, isolation, extraProperties, sshHost, sshPort, sshUser, sshPassword, sshLocalPort, sshKeyPath, sshKeyPassphrase);
    }

    public DbConnectionInfo withColorTag(String value) {
        return new DbConnectionInfo(id, name, driverId, url, user, password, autoCommit, readOnly, value, loginTimeoutSeconds, isolation, extraProperties, sshHost, sshPort, sshUser, sshPassword, sshLocalPort, sshKeyPath, sshKeyPassphrase);
    }

    public DbConnectionInfo withId(String value) {
        return new DbConnectionInfo(value, name, driverId, url, user, password, autoCommit, readOnly, colorTag, loginTimeoutSeconds, isolation, extraProperties, sshHost, sshPort, sshUser, sshPassword, sshLocalPort, sshKeyPath, sshKeyPassphrase);
    }

    public DbConnectionInfo withLoginTimeoutSeconds(int value) {
        return new DbConnectionInfo(id, name, driverId, url, user, password, autoCommit, readOnly, colorTag,
                value, isolation, extraProperties, sshHost, sshPort, sshUser, sshPassword, sshLocalPort, sshKeyPath, sshKeyPassphrase);
    }

    public DbConnectionInfo withIsolation(String value) {
        return new DbConnectionInfo(id, name, driverId, url, user, password, autoCommit, readOnly, colorTag,
                loginTimeoutSeconds, value, extraProperties, sshHost, sshPort, sshUser, sshPassword, sshLocalPort, sshKeyPath, sshKeyPassphrase);
    }

    public DbConnectionInfo withExtraProperties(String value) {
        return new DbConnectionInfo(id, name, driverId, url, user, password, autoCommit, readOnly, colorTag,
                loginTimeoutSeconds, isolation, value, sshHost, sshPort, sshUser, sshPassword, sshLocalPort, sshKeyPath, sshKeyPassphrase);
    }

    public DbConnectionInfo withSsh(String host, int port, String user, String password, int localPort) {
        return new DbConnectionInfo(id, name, driverId, url, user, password, autoCommit, readOnly, colorTag,
                loginTimeoutSeconds, isolation, extraProperties, host, port, user, password, localPort,
                sshKeyPath, sshKeyPassphrase);
    }

    public DbConnectionInfo withSshKey(String keyPath, String passphrase) {
        return new DbConnectionInfo(id, name, driverId, url, user, password, autoCommit, readOnly, colorTag,
                loginTimeoutSeconds, isolation, extraProperties, sshHost, sshPort, sshUser, sshPassword,
                sshLocalPort, keyPath, passphrase);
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
