package net.thevpc.dbclient.core.session;

import net.thevpc.dbclient.core.DbClientException;
import net.thevpc.dbclient.core.model.DbConnectionInfo;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Database dump/restore helpers: uses native command-line tools for PostgreSQL, MySQL/MariaDB
 * and SQLite, and H2's built-in SCRIPT/RUNSCRIPT statements for H2 connections. Passwords are
 * only passed through child-process environment variables, never through command-line arguments.
 */
public final class NativeDbTools {
    public enum PlanMode { PROCESS, H2_SCRIPT }

    public record CommandPlan(PlanMode mode, String program, List<String> args, Map<String, String> env,
                              Path inputFile, Path outputFile, String description) {
    }

    public record ToolStatus(boolean supported, boolean dumpAvailable, boolean restoreAvailable,
                             String dumpTool, String restoreTool, String note) {
    }

    private record UrlParts(String host, int port, String database, String file) {
    }

    private NativeDbTools() {
    }

    public static ToolStatus status(DbConnectionInfo info) {
        if (info == null) {
            return new ToolStatus(false, false, false, "", "", "No connection selected");
        }
        String id = normalizeDriver(info);
        if (id.equals("h2")) {
            return new ToolStatus(true, true, true, "H2 SCRIPT TO", "H2 RUNSCRIPT FROM",
                    "Uses built-in H2 SCRIPT/RUNSCRIPT on the active connection.");
        }
        if (id.equals("postgresql")) {
            String dump = findOnPath("pg_dump");
            String restore = findOnPath("psql");
            return new ToolStatus(true, dump != null, restore != null,
                    dump == null ? "pg_dump" : dump, restore == null ? "psql" : restore,
                    (dump == null || restore == null) ? "Install PostgreSQL client tools (pg_dump, psql) on PATH." : "");
        }
        if (id.equals("mysql") || id.equals("mariadb")) {
            String dump = findOnPath("mariadb-dump");
            if (dump == null) {
                dump = findOnPath("mysqldump");
            }
            String restore = findOnPath("mariadb");
            if (restore == null) {
                restore = findOnPath("mysql");
            }
            return new ToolStatus(true, dump != null, restore != null,
                    dump == null ? "mysqldump" : dump, restore == null ? "mysql" : restore,
                    (dump == null || restore == null) ? "Install MySQL/MariaDB client tools on PATH." : "");
        }
        if (id.equals("sqlite")) {
            String cli = findOnPath("sqlite3");
            return new ToolStatus(true, cli != null, cli != null,
                    cli == null ? "sqlite3" : cli, cli == null ? "sqlite3" : cli,
                    cli == null ? "Install the sqlite3 command-line tool on PATH." : "");
        }
        return new ToolStatus(false, false, false, "", "", "Native dump/restore is supported for PostgreSQL, MySQL/MariaDB, SQLite and H2.");
    }

    public static String dump(JdbcSession session, Path target) throws IOException, InterruptedException {
        if (session == null) {
            throw new DbClientException("No active connection");
        }
        Path absolute = target.toAbsolutePath();
        if (absolute.getParent() != null) {
            Files.createDirectories(absolute.getParent());
        }
        CommandPlan plan = dumpPlan(session.info(), absolute);
        if (plan.mode() == PlanMode.H2_SCRIPT) {
            String sql = "SCRIPT TO '" + escapeSqlString(absolute.toString()) + "'";
            QueryBatch batch = session.executeScript(sql, 10, 600);
            if (!batch.success()) {
                throw new DbClientException("H2 dump failed: " + batch.error());
            }
            return "Exported H2 database to " + absolute + " using SCRIPT TO";
        }
        runProcess(plan, session.info());
        return "Exported " + session.info().name() + " to " + absolute + " using " + plan.program();
    }

    public static String restore(JdbcSession session, Path source) throws IOException, InterruptedException {
        if (session == null) {
            throw new DbClientException("No active connection");
        }
        Path absolute = source.toAbsolutePath();
        if (!Files.isRegularFile(absolute)) {
            throw new DbClientException("Dump file not found: " + absolute);
        }
        CommandPlan plan = restorePlan(session.info(), absolute);
        if (plan.mode() == PlanMode.H2_SCRIPT) {
            String sql = "RUNSCRIPT FROM '" + escapeSqlString(absolute.toString()) + "'";
            QueryBatch batch = session.executeScript(sql, 10, 600);
            if (!batch.success()) {
                throw new DbClientException("H2 restore failed: " + batch.error());
            }
            return "Restored H2 database from " + absolute + " using RUNSCRIPT FROM";
        }
        runProcess(plan, session.info());
        return "Restored " + session.info().name() + " from " + absolute + " using " + plan.program();
    }

    public static CommandPlan dumpPlan(DbConnectionInfo info, Path target) {
        ToolStatus status = status(info);
        if (!status.supported()) {
            throw new DbClientException(status.note());
        }
        if (!status.dumpAvailable()) {
            throw new DbClientException("Dump tool is not available: " + status.note());
        }
        String id = normalizeDriver(info);
        if (id.equals("h2")) {
            return new CommandPlan(PlanMode.H2_SCRIPT, "h2", List.of(), Map.of(), null, target, "H2 SCRIPT TO");
        }
        UrlParts parts = parseUrl(id, info.url());
        String user = info.user() == null ? "" : info.user();
        String password = info.password() == null ? "" : info.password();
        Map<String, String> env = new LinkedHashMap<>();
        List<String> args = new ArrayList<>();
        if (id.equals("postgresql")) {
            if (!password.isEmpty()) {
                env.put("PGPASSWORD", password);
            }
            args.add("-h");
            args.add(hostOrDefault(parts, "localhost"));
            args.add("-p");
            args.add(Integer.toString(portOrDefault(parts, 5432)));
            if (!user.isEmpty()) {
                args.add("-U");
                args.add(user);
            }
            if (parts.database() != null && !parts.database().isBlank()) {
                args.add("-d");
                args.add(parts.database());
            }
            args.add("-f");
            args.add(target.toAbsolutePath().toString());
            return new CommandPlan(PlanMode.PROCESS, status.dumpTool(), args, env, null, null,
                    "pg_dump " + parts.database());
        }
        if (id.equals("mysql") || id.equals("mariadb")) {
            if (!password.isEmpty()) {
                env.put("MYSQL_PWD", password);
            }
            args.add("-h");
            args.add(hostOrDefault(parts, "localhost"));
            args.add("-P");
            args.add(Integer.toString(portOrDefault(parts, 3306)));
            if (!user.isEmpty()) {
                args.add("-u");
                args.add(user);
            }
            args.add("--routines");
            args.add("--triggers");
            args.add("--single-transaction");
            args.add("--result-file=" + target.toAbsolutePath());
            if (parts.database() != null && !parts.database().isBlank()) {
                args.add(parts.database());
            }
            return new CommandPlan(PlanMode.PROCESS, status.dumpTool(), args, env, null, null,
                    status.dumpTool() + " " + parts.database());
        }
        if (id.equals("sqlite")) {
            if (parts.file() == null || parts.file().isBlank()) {
                throw new DbClientException("Cannot determine SQLite database file from URL: " + info.url());
            }
            args.add(parts.file());
            args.add(".dump");
            return new CommandPlan(PlanMode.PROCESS, status.dumpTool(), args, env, null, target,
                    "sqlite3 " + parts.file() + " .dump");
        }
        throw new DbClientException("Unsupported driver for dump: " + id);
    }

    public static CommandPlan restorePlan(DbConnectionInfo info, Path source) {
        ToolStatus status = status(info);
        if (!status.supported()) {
            throw new DbClientException(status.note());
        }
        if (!status.restoreAvailable()) {
            throw new DbClientException("Restore tool is not available: " + status.note());
        }
        String id = normalizeDriver(info);
        if (id.equals("h2")) {
            return new CommandPlan(PlanMode.H2_SCRIPT, "h2", List.of(), Map.of(), source, null, "H2 RUNSCRIPT FROM");
        }
        UrlParts parts = parseUrl(id, info.url());
        String user = info.user() == null ? "" : info.user();
        String password = info.password() == null ? "" : info.password();
        Map<String, String> env = new LinkedHashMap<>();
        List<String> args = new ArrayList<>();
        if (id.equals("postgresql")) {
            if (!password.isEmpty()) {
                env.put("PGPASSWORD", password);
            }
            args.add("-h");
            args.add(hostOrDefault(parts, "localhost"));
            args.add("-p");
            args.add(Integer.toString(portOrDefault(parts, 5432)));
            if (!user.isEmpty()) {
                args.add("-U");
                args.add(user);
            }
            if (parts.database() != null && !parts.database().isBlank()) {
                args.add("-d");
                args.add(parts.database());
            }
            args.add("-v");
            args.add("ON_ERROR_STOP=1");
            args.add("-f");
            args.add(source.toAbsolutePath().toString());
            return new CommandPlan(PlanMode.PROCESS, status.restoreTool(), args, env, null, null,
                    "psql " + parts.database());
        }
        if (id.equals("mysql") || id.equals("mariadb")) {
            if (!password.isEmpty()) {
                env.put("MYSQL_PWD", password);
            }
            args.add("-h");
            args.add(hostOrDefault(parts, "localhost"));
            args.add("-P");
            args.add(Integer.toString(portOrDefault(parts, 3306)));
            if (!user.isEmpty()) {
                args.add("-u");
                args.add(user);
            }
            if (parts.database() != null && !parts.database().isBlank()) {
                args.add(parts.database());
            }
            return new CommandPlan(PlanMode.PROCESS, status.restoreTool(), args, env, source, null,
                    status.restoreTool() + " " + parts.database());
        }
        if (id.equals("sqlite")) {
            if (parts.file() == null || parts.file().isBlank()) {
                throw new DbClientException("Cannot determine SQLite database file from URL: " + info.url());
            }
            args.add(parts.file());
            return new CommandPlan(PlanMode.PROCESS, status.restoreTool(), args, env, source, null,
                    "sqlite3 " + parts.file());
        }
        throw new DbClientException("Unsupported driver for restore: " + id);
    }

    private static void runProcess(CommandPlan plan, DbConnectionInfo info) throws IOException, InterruptedException {
        ProcessBuilder pb = new ProcessBuilder();
        List<String> command = new ArrayList<>();
        command.add(plan.program());
        command.addAll(plan.args());
        pb.command(command);
        pb.environment().putAll(plan.env());
        if (plan.outputFile() != null) {
            pb.redirectOutput(plan.outputFile().toFile());
        }
        if (plan.inputFile() != null) {
            pb.redirectInput(plan.inputFile().toFile());
        }
        Path errorFile = Files.createTempFile("dbclient-tool-", ".err");
        try {
            pb.redirectError(errorFile.toFile());
            Process process = pb.start();
            int exit = process.waitFor();
            String errors = Files.exists(errorFile)
                    ? Files.readString(errorFile, StandardCharsets.UTF_8).trim() : "";
            if (exit != 0) {
                throw new DbClientException(plan.program() + " failed with exit code " + exit
                        + (errors.isEmpty() ? "" : ": " + errors));
            }
        } finally {
            try {
                Files.deleteIfExists(errorFile);
            } catch (IOException ignored) {
            }
        }
    }

    private static String normalizeDriver(DbConnectionInfo info) {
        String id = info.driverId() == null ? "" : info.driverId().trim().toLowerCase(Locale.ROOT);
        if (id.startsWith("mysql")) {
            return "mysql";
        }
        if (id.startsWith("maria")) {
            return "mariadb";
        }
        if (id.startsWith("postgres")) {
            return "postgresql";
        }
        if (id.startsWith("sqlite")) {
            return "sqlite";
        }
        if (id.startsWith("h2")) {
            return "h2";
        }
        return id;
    }

    private static UrlParts parseUrl(String driverId, String url) {
        if (url == null) {
            return new UrlParts("localhost", 0, "", "");
        }
        String raw = url.trim();
        if (driverId.equals("sqlite")) {
            String file = raw;
            if (file.startsWith("jdbc:sqlite:")) {
                file = file.substring("jdbc:sqlite:".length());
            }
            int q = file.indexOf('?');
            if (q >= 0) {
                file = file.substring(0, q);
            }
            if (file.startsWith("file:")) {
                file = file.substring("file:".length());
            }
            return new UrlParts("localhost", 0, "", file);
        }
        String rest = raw;
        int jdbc = rest.indexOf("jdbc:");
        if (jdbc >= 0) {
            rest = rest.substring(jdbc + 5);
        }
        int schemeEnd = rest.indexOf("://");
        String credentials = "";
        if (schemeEnd >= 0) {
            rest = rest.substring(schemeEnd + 3);
            int slash = rest.indexOf('/');
            String authority = slash >= 0 ? rest.substring(0, slash) : rest;
            String tail = slash >= 0 ? rest.substring(slash + 1) : "";
            int q = tail.indexOf('?');
            if (q >= 0) {
                tail = tail.substring(0, q);
            }
            int at = authority.lastIndexOf('@');
            if (at >= 0) {
                credentials = authority.substring(0, at);
                authority = authority.substring(at + 1);
            }
            String host = authority;
            int port = 0;
            int colon = authority.lastIndexOf(':');
            if (colon > 0 && !authority.startsWith("[")) {
                host = authority.substring(0, colon);
                port = parseInt(authority.substring(colon + 1));
            } else {
                int portStart = authority.lastIndexOf(':');
                if (authority.startsWith("[") && portStart > 0) {
                    host = authority.substring(1, authority.indexOf(']'));
                    port = parseInt(authority.substring(portStart + 1));
                }
            }
            String db = tail;
            int semi = db.indexOf(';');
            if (semi >= 0) {
                db = db.substring(0, semi);
            }
            return new UrlParts(host, port, db, null);
        }
        return new UrlParts("localhost", 0, "", null);
    }

    private static int parseInt(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (RuntimeException e) {
            return 0;
        }
    }

    private static String hostOrDefault(UrlParts p, String def) {
        return p.host() == null || p.host().isBlank() ? def : p.host();
    }

    private static int portOrDefault(UrlParts p, int def) {
        return p.port() > 0 ? p.port() : def;
    }

    private static String escapeSqlString(String value) {
        return value.replace("'", "''");
    }

    static String findOnPath(String executable) {
        String pathEnv = System.getenv("PATH");
        if (pathEnv == null || pathEnv.isBlank()) {
            return null;
        }
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        boolean windows = os.contains("win");
        for (String dir : pathEnv.split(java.io.File.pathSeparator)) {
            if (dir.isBlank()) {
                continue;
            }
            for (String candidate : windows
                    ? List.of(executable + ".exe", executable + ".cmd", executable + ".bat", executable)
                    : List.of(executable)) {
                Path p = Path.of(dir, candidate);
                if (Files.isRegularFile(p) && (windows || Files.isExecutable(p))) {
                    return p.toString();
                }
            }
        }
        return null;
    }
}
