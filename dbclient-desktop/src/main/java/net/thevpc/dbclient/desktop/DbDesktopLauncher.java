package net.thevpc.dbclient.desktop;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.EnumSet;

/** Desktop launcher integration for Nuts {@code @NAppInstall}/{@code @NAppUninstall} hooks. */
public final class DbDesktopLauncher {
    public static final String DESKTOP_FILE = "dbclient.desktop";
    public static final String COMMAND_FILE = "dbclient";

    private DbDesktopLauncher() {
    }

    public static Path desktopFile(Path home) {
        return home.resolve(".local").resolve("share").resolve("applications").resolve(DESKTOP_FILE);
    }

    public static Path commandFile(Path home) {
        return home.resolve(".local").resolve("bin").resolve(COMMAND_FILE);
    }

    public static Path install(Path home, String command) throws IOException {
        String launch = command == null || command.isBlank() ? COMMAND_FILE : command.trim();
        Path cmd = commandFile(home);
        if (cmd.getParent() != null) {
            Files.createDirectories(cmd.getParent());
        }
        Files.writeString(cmd, "#!/bin/sh\nexec " + launch + " \"$@\"\n", StandardCharsets.UTF_8);
        try {
            Files.setPosixFilePermissions(cmd, EnumSet.of(
                    PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE,
                    PosixFilePermission.GROUP_READ, PosixFilePermission.GROUP_EXECUTE,
                    PosixFilePermission.OTHERS_READ, PosixFilePermission.OTHERS_EXECUTE));
        } catch (UnsupportedOperationException | IOException ignored) {
        }
        Path desktop = desktopFile(home);
        if (desktop.getParent() != null) {
            Files.createDirectories(desktop.getParent());
        }
        String entry = "[Desktop Entry]\n"
                + "Type=Application\n"
                + "Name=dbclient - SQL Workbench\n"
                + "Comment=Modern JDBC database client\n"
                + "Exec=" + cmd.toAbsolutePath() + " %U\n"
                + "Terminal=false\n"
                + "Categories=Development;Database;Utility;\n"
                + "StartupWMClass=dbclient\n";
        Files.writeString(desktop, entry, StandardCharsets.UTF_8);
        return desktop;
    }

    public static boolean uninstall(Path home) {
        boolean removed = false;
        try {
            removed |= Files.deleteIfExists(commandFile(home));
        } catch (IOException ignored) {
        }
        try {
            removed |= Files.deleteIfExists(desktopFile(home));
        } catch (IOException ignored) {
        }
        return removed;
    }

    public static String currentCommand() {
        String override = System.getProperty("dbclient.launcher", "");
        return override.isBlank() ? COMMAND_FILE : override;
    }

    public static Path installCurrent() throws IOException {
        return install(Path.of(System.getProperty("user.home", ".")), currentCommand());
    }

    public static boolean uninstallCurrent() {
        return uninstall(Path.of(System.getProperty("user.home", ".")));
    }
}
