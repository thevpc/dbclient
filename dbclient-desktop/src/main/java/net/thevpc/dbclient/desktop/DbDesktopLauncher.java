package net.thevpc.dbclient.desktop;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;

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

    public static Path windowsCommandFile(Path home) {
        return home.resolve(".local").resolve("bin").resolve(COMMAND_FILE + ".cmd");
    }

    public static Path macApplicationFile(Path home) {
        return home.resolve(".local").resolve("bin").resolve(COMMAND_FILE + ".command");
    }

    public static Path macApplicationBundle(Path home) {
        return home.resolve("Applications").resolve("dbclient.app").resolve("Contents").resolve("MacOS").resolve("dbclient");
    }

    public static Path install(Path home, String command) throws IOException {
        return install(home, command, System.getProperty("os.name", "Linux"));
    }

    /** Installs launcher integration appropriate for the given OS name (Linux, macOS or Windows). */
    public static Path install(Path home, String command, String osName) throws IOException {
        String launch = command == null || command.isBlank() ? COMMAND_FILE : command.trim();
        String os = osName == null ? "" : osName.toLowerCase(Locale.ROOT);
        if (os.contains("win")) {
            Path cmd = windowsCommandFile(home);
            if (cmd.getParent() != null) {
                Files.createDirectories(cmd.getParent());
            }
            Files.writeString(cmd, "@echo off\r\n" + launch + " %*\r\n", StandardCharsets.UTF_8);
            return cmd;
        }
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
        if (os.contains("mac") || os.contains("darwin")) {
            Path mac = macApplicationFile(home);
            Files.writeString(mac, "#!/bin/sh\nexec " + launch + " \"$@\"\n", StandardCharsets.UTF_8);
            try {
                Files.setPosixFilePermissions(mac, EnumSet.of(
                        PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE,
                        PosixFilePermission.GROUP_READ, PosixFilePermission.GROUP_EXECUTE,
                        PosixFilePermission.OTHERS_READ, PosixFilePermission.OTHERS_EXECUTE));
            } catch (UnsupportedOperationException | IOException ignored) {
            }
            Path bundle = macApplicationBundle(home);
            if (bundle.getParent() != null) {
                Files.createDirectories(bundle.getParent());
            }
            Files.writeString(bundle, "#!/bin/sh\nexec " + launch + " \"$@\"\n", StandardCharsets.UTF_8);
            return bundle;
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

    /** All files that may be created on any platform; useful for uninstall and packaging checks. */
    public static List<Path> launcherFiles(Path home) {
        List<Path> files = new ArrayList<>();
        files.add(commandFile(home));
        files.add(windowsCommandFile(home));
        files.add(macApplicationFile(home));
        files.add(macApplicationBundle(home));
        files.add(desktopFile(home));
        return files;
    }

    public static boolean uninstall(Path home) {
        boolean removed = false;
        for (Path p : launcherFiles(home)) {
            try {
                removed |= Files.deleteIfExists(p);
            } catch (IOException ignored) {
            }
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
