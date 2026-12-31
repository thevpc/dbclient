package net.thevpc.dbclient.core;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Owns every on-disk location used by dbclient. Defaults to {@code ~/.dbclient} and can be
 * redirected with the {@code dbclient.home} system property (tests and portable installs).
 */
public final class DbPaths {
    private DbPaths() {
    }

    public static Path home() {
        String override = System.getProperty("dbclient.home");
        if (override == null || override.isBlank()) {
            override = System.getProperty("user.home", ".") + "/.dbclient";
        }
        return Paths.get(override).toAbsolutePath().normalize();
    }

    public static Path ensureHome() {
        return ensureDirectory(home());
    }

    public static Path ensureDirectory(Path dir) {
        try {
            Files.createDirectories(dir);
            return dir;
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot create directory " + dir, e);
        }
    }

    public static Path configFile() {
        return home().resolve("dbclient.properties");
    }

    public static Path exportDirectory() {
        return ensureDirectory(home().resolve("exports"));
    }
}
