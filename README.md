# dbclient — modern SQL Workbench for Nuts (NAF)

`dbclient` is a modern JDBC database client built as a **Nuts Application Framework (NAF)** desktop app and migrated to **Java 25**. It replaces the legacy NetBeans/PRS plugin manager with a Nuts-native micro-kernel based on `NClassLoader` + `NServiceLoader`.

![status](https://img.shields.io/badge/Java-25-blue) ![NAF](https://img.shields.io/badge/Nuts-NAF-1.2.0-blue)

![dbclient SQL editor and result grid](docs/screenshots/sql-editor-results.png)

## Highlights

### Modern UI/UX
- FlatLaf-based **Graphite (dark)** / **Paper (light)** themes with live switching, system theme detection and HiDPI scaling.
- Clean workspace layout: connection sidebar with lazy schema explorer, tabbed query workspaces, welcome/home tab, global toolbar, menu bar and status bar.
- **DB-aware SQL editor** based on RSyntaxTextArea with SQL syntax highlighting, code folding, bracket matching, line numbers, alias/table/column-aware autocomplete driven by the active dialect (`Ctrl+Space`), statement outline popup, named parameters (`:name` / `${name}`), destructive-statement confirmation, find & replace (`Ctrl+F` / `Ctrl+H`), comment toggle (`Ctrl+/`), duplicate (`Ctrl+D`), select statement/line, formatting (`Shift+Ctrl+F`), dialect-aware explain plan (`Ctrl+E`) and configurable font/tab size/wrap.
- **Localization**: English, French, German, Dutch and Arabic (RTL) UI bundles with `--locale=<en|fr|de|nl|ar>` and Settings language selector.
- **Dialect engine** (`DbDialect`): keywords/functions, identifier quoting, preview/limit syntax, explain syntax, system schemas, SQL Server `GO` batches, MySQL `DELIMITER` scripts and transaction/DDL metadata for H2, PostgreSQL, MySQL/MariaDB, Oracle, SQL Server, SQLite, Derby, HSQLDB.
- **Result grid** with sorting, quick row filtering, **advanced filter builder** (per-column operators, AND/OR, regex/NULL/empty checks), **Group / Pivot** aggregation in memory, multi-cell/click copy, enhanced cell viewer (Text / Hex / JSON pretty / Image), inline row editor, insert-row dialog, spreadsheet-like **Batch Edit** with Save/Revert backed by primary keys, real **server-side cursor paging** (`Load more` keeps a streaming cursor open), NULL/bytes display and selected-rows or full-result export to CSV/TSV/JSON/XML/TSON/SQL INSERT (plus Markdown/Excel via plugins).
- **SQL tooling**: static **SQL lint** with issue list and jump-to-line, **parameterized statement preview** (substitute `:name` / `${name}` values before execution), dialect-aware formatter, CTE-aware completion, **result layout modes** (below editor / right of editor / tabbed with editor), SQL bookmarks manager, outline navigator and explain plan tree view.
- **Operations**: **Driver Manager** (inspect coordinates, test-load driver classes), **Dump / Restore** via native `pg_dump`/`psql`, `mysqldump`/`mysql`/`mariadb-dump`, `sqlite3` or H2 `SCRIPT`/`RUNSCRIPT` (passwords only passed via environment variables), **Scheduled Tasks** (recurring SQL scripts with run log/history), optional **JDBC connection pooling**, and **SOCKS5/HTTP proxy** configuration (SOCKS5 for direct JDBC and SSH; HTTP CONNECT for SSH tunnels).
- **Async query execution** with cancellation, per-statement result tabs, inline error panels, execution summary, full query history browser, recent SQL files menu, workspace restore (open tabs + open connections) and multi-window support (`File → New Window`).
- **Data tools**: search text across all tables/columns, generic plugin-based import (CSV / JSON / TSON built-in, Excel via plugin) with header/delimiter/NULL options, insert-row dialog, table structure viewer with Columns / Indexes / Foreign Keys / Triggers / DDL tabs (Copy DDL / Open DDL in editor), schema explorer folders for Tables / Views / Routines / Sequences / Triggers, explorer SQL generators (SELECT / INSERT / full CREATE DDL / DROP / RENAME / CLONE), embedded H2 TCP + web console + PostgreSQL-wire-protocol server manager.
- Connection dialog with driver presets, host/port/database URL builder, connection tester, auto-commit/read-only, transaction isolation, login timeout, extra driver properties (SSL etc.), **proxy** settings and **SSH tunnel** port forwarding (system OpenSSH for keys/config/ProxyJump/ProxyCommand, JSch for password auth or fallback; default ~/.ssh keys are tried when no credential is set).
- Passwords (database + SSH) are stored through **Nuts `NSecurityManager`**: when an OS keychain backend is available (KWallet / libsecret `secret-tool` / macOS Keychain / Windows DPAPI) the secret lives in the native OS keychain; otherwise Nuts' encrypted default agent is used. Legacy `enc:v1` AES-GCM values remain readable.
- Plugin manager showing built-in and external plugins, their Maven coordinate source, warnings, add/remove coordinates, **enable/disable**, **hot reload** without restarting, dependency ordering/version checks, custom editor actions and custom result views, plus a **plugin catalog** (bundled entries and optional `plugins.catalog=<path-or-url>` TSV source) with one-click coordinate installation.

### Nuts NAF application
- Entry point `net.thevpc.dbclient.desktop.DbClientApp` is annotated with `@NApp` and uses `NApplication.builder(args).run()`.
- Lifecycle hooks: `@NAppRun`, `@NAppInstall`, `@NAppUpdate`, `@NAppUninstall` (desktop/CLI launcher integration).
- Nuts workspace is required before plugin resolution (`Nuts.require()`).
- NAF packaging metadata in `dbclient-desktop/pom.xml` (`nuts.application=true`, `nuts.gui=true`, categories, generic name).

### Nuts plugin architecture (no plugin folder download)
The plugin system was **fully replaced**:

| Legacy (removed) | New (active) |
| --- | --- |
| `plugin.xml` descriptors downloaded/scanned from plugin folders | `META-INF/services/net.thevpc.dbclient.core.plugin.DbClientPlugin` |
| PRS `PluginManager`, `URLClassLoader`, manual jar copying | `DbPluginLoader` using Nuts `NId` + `NClassLoader.ofPreferred(...)` + `NServiceLoader` |
| Built-in/system plugin folder | Built-ins discovered from the app classpath with `NServiceLoader` |
| Plugin install bundled inside app | `nuts install` / Maven repository / `--plugins=group:artifact:version` |

Plugins are declared as **Maven/Nuts coordinates** (e.g. `net.thevpc.dbclient.examples:dbclient-plugin-hello:1.0.0`). Nuts resolves the artifact and its transitive dependencies, caches it in its workspace and loads it through `NClassLoader`; `NServiceLoader` instantiates the plugin classes. There is no ad-hoc plugin directory scan and no `URLClassLoader` in the new code.

Coordinates are read from (in order):
1. `plugins=` in `~/.dbclient/dbclient.properties` (overridable with `-Ddbclient.home=...`);
2. the `dbclient.plugins` system property (`-Ddbclient.plugins=...`);
3. the `--plugins=a,b,...` CLI option.

Both Maven `group:artifact:version` and Nuts `group:artifact#version` formats are accepted.

### Java 25
- All modules compile with `maven.compiler.release=25` and use modern Java (`record`, text blocks, pattern matching, `HexFormat`, `ProcessHandle`, etc.).
- Legacy NetBeans/PRS sources, `plugin.xml` descriptors and old runtime folders were removed from the repository; the git history still preserves them if needed.

## Project layout

```text
dbclient/
├── pom.xml                         # new root builder (Java 25, modules below)
├── dbclient-core/                  # headless engine, SPI, SQL tooling, config, plugin loader
│   └── src/main/java/net/thevpc/dbclient/core/
│       ├── config/DbConfig.java
│       ├── model/…                 # DbConnectionInfo, DbQueryHistoryEntry
│       ├── plugin/…                # DbClientPlugin, DbPluginLoader, DbClientRegistry, CoreDbPlugin
│       ├── spi/…                   # DbDriverProvider, DbResultExporter, DbDriverManager, built-ins
│       ├── sql/…                   # SqlScriptSplitter, SqlFormatter
│       └── session/…               # JdbcSession, QueryBatch/QueryResultSet, TableInfo/TableColumn
├── dbclient-desktop/               # NAF Swing application
│   └── src/main/java/net/thevpc/dbclient/desktop/
│       ├── DbClientApp.java        # @NApp entry point
│       ├── DbClientKernel.java     # micro-kernel loading plugins via Nuts
│       ├── DbMainFrame.java        # workspace shell (menus, toolbar, tabs, status)
│       ├── SessionManager.java
│       ├── api/…                   # DbShell, DbDesktopPlugin, DbWorkspaceAction, DbExplorerAction
│       ├── plugin/…                # DbDesktopCorePlugin
│       └── ui/…                    # theme, icons, dialogs, editor, result grid, sidebar
└── examples/
    ├── dbclient-plugin-hello/      # external plugin: Markdown exporter + actions
    └── dbclient-plugin-excel/      # external plugin: XLSX exporter + importer (Apache POI)
```

## Build & run

Requirements: JDK 25 and Maven 3.9+ (offline-friendly if dependencies are cached).

```bash
cd dbclient
mvn -o install -DskipTests     # builds core, desktop and example plugin
mvn -o test                    # runs unit tests (H2 in-memory JDBC tests)
```

Run via Nuts (recommended):

```bash
nuts net.thevpc.dbclient:dbclient-desktop#1.2.0.0
```

Run directly from the built classes:

```bash
CP="dbclient-desktop/target/classes:dbclient-core/target/classes:$(cat /path/to/deps.cp)"
java -cp "$CP" net.thevpc.dbclient.desktop.DbClientApp
```

### CLI options

```text
--connection, -c <id|name>   connect to a saved connection at startup
--open, -o <file.sql>        open a SQL file in a new editor tab
--theme=<system|light|dark|contrast>  UI theme
--scale=<0.75..3.0>          UI zoom factor (0 = auto)
--plugins=<a,b,...>          additional plugin Maven coordinates
--help, -h                   show help
--version, -v                print version
-Ddbclient.home=<dir>        override ~/.dbclient
-Ddbclient.plugins=<coords>  additional coordinates applied to every run
```

## Built-in JDBC drivers

Driver providers are registered by the built-in `CoreDbPlugin`. Bundled H2 is always available; other drivers are resolved on demand by Nuts from Maven coordinates the first time they are used:

| Id | Driver | Resolution |
| --- | --- | --- |
| `h2` | H2 Database | bundled |
| `postgresql` | PostgreSQL | `org.postgresql:postgresql:42.7.7` |
| `mysql` | MySQL | `com.mysql:mysql-connector-j:9.1.0` |
| `mariadb` | MariaDB | `org.mariadb.jdbc:mariadb-java-client:3.5.1` |
| `sqlite` | SQLite | `org.xerial:sqlite-jdbc:3.50.3.0` |
| `sqlserver` | Microsoft SQL Server | `com.microsoft.sqlserver:mssql-jdbc:12.8.1.jre11` |
| `oracle` | Oracle Database | `com.oracle.database.jdbc:ojdbc11:23.2.0.0` |
| `derby` | Apache Derby | `org.apache.derby:derby:10.13.1.1` |
| `hsqldb` | HSQLDB | `org.hsqldb:hsqldb:2.7.4` |

Plugins can add or override drivers by registering another `DbDriverProvider`.

## Writing a plugin

1. Create a Maven project depending on `net.thevpc.dbclient:dbclient-core:1.2.0.0` (and `dbclient-desktop:1.2.0.0` for UI extensions) with `provided` scope.
2. Implement `DbClientPlugin` or `DbDesktopPlugin`:
   - `init(DbClientContext)` — core extensions: `DbDriverProvider`, `DbResultExporter`;
   - `initDesktop(DbDesktopContext)` — UI extensions: `DbWorkspaceAction`, `DbExplorerAction`.
3. Register the implementation in `src/main/resources/META-INF/services/net.thevpc.dbclient.core.plugin.DbClientPlugin`.
4. `mvn install` (local Maven repo) or publish to any repository visible to Nuts.
5. Start with `--plugins=group:artifact:version` or add it in **Tools → Plugins…**.

The complete working example is [`examples/dbclient-plugin-hello`](examples/dbclient-plugin-hello):

```bash
cd dbclient
mvn -o install -DskipTests
java -cp "$CP" net.thevpc.dbclient.desktop.DbClientApp \
  --plugins=net.thevpc.dbclient.examples:dbclient-plugin-hello:1.0.0
```

It contributes:
- a Markdown result exporter (`DbResultExporter`);
- a demo JDBC driver provider (`DbDriverProvider`, id `h2-demo`);
- a custom result view tab (`DbResultViewProvider`);
- a SQL editor "Open Selection in New Tab" action (`DbSqlEditorAction`);
- a "Copy Qualified Name (plugin)" explorer action (`DbExplorerAction`);
- a "Hello Plugin…" Tools menu action (`DbWorkspaceAction`).

A second external plugin, `examples/dbclient-plugin-excel`, adds an XLSX result exporter and an XLSX/XLS table importer (`DbTableImporter`) using Apache POI:

```bash
--plugins=net.thevpc.dbclient.plugins:dbclient-plugin-excel:1.0.0
```

## Assessment of the legacy implementation

The original project (0.5.9) was a 2006–2008 NetBeans/PRS Swing application (~930 Java files, ~113k LOC) with:
- an embedded PRS plugin manager that downloaded jars into a local `plugins/` folder, used `URLClassLoader` and XML `plugin.xml` descriptors;
- hard coupling between core APIs and old `thevpc-common-prs` / `thevpc-common-swing` libraries;
- legacy Java 8 sources, old look-and-feel/metals, splash screen, multiple icon/language/plaf plugins and per-database plugins;
- no NAF lifecycle, no Nuts coordinate resolution and no modern editor/result-grid UX.

This migration:
1. builds a clean headless core (`dbclient-core`) and modern Swing desktop (`dbclient-desktop`);
2. replaces the plugin manager **completely** with Nuts `NClassLoader` + `NServiceLoader` and a typed extension registry;
3. introduces modern FlatLaf UI/UX, SQL editor, schema explorer, async query engine, result grid and exporters;
4. adds NAF application lifecycle (`@NApp`, `@NAppRun`, install/update/uninstall);
5. targets Java 25 across the new build.

Legacy sources, old plugin descriptors and old runtime folders were removed from the repository (preserved in git history). Old PRS `plugin.xml` plugins should be ported to the new `DbClientPlugin` SPI; see [`docs/PLUGIN_PORTING.md`](docs/PLUGIN_PORTING.md) for the concept mapping and checklist, and the `examples/` modules for complete templates.

## Documentation

- [`docs/USER_GUIDE.md`](docs/USER_GUIDE.md) — feature guide with screenshots, shortcuts, result grid/data tools, plugins, settings and security.
- [`docs/screenshots/`](docs/screenshots/) — light SQL editor/result grid and dark theme screenshots.
- [`docs/PLUGIN_PORTING.md`](docs/PLUGIN_PORTING.md) — migrating legacy PRS/`plugin.xml` plugins to the Nuts SPI and plugin catalog.
- `.github/workflows/ci.yml` — Maven build/test plus headless Xvfb GUI smoke test.

## Testing

```bash
mvn -o test          # unit tests: H2 in-memory JDBC, config, SQL tooling, UI headless tests
mvn -o clean install # full build of core, desktop and example plugins
```

Opt-in live database integration tests are skipped unless you provide a JDBC URL (and optionally
user/password) for each driver you want to smoke-test. Example for PostgreSQL:

```bash
mvn -o -pl dbclient-core test \
  -Ddbclient.it.postgresql.url=jdbc:postgresql://localhost:5432/test \
  -Ddbclient.it.postgresql.user=postgres \
  -Ddbclient.it.postgresql.password=secret
```

The same keys work for `mysql`, `mariadb`, `sqlite`, `sqlserver`, `oracle`, `derby` and `hsqldb`
(or use environment variables `DBCLIENT_IT_<DRIVER>_URL`, `_USER`, `_PASSWORD`).

Native dump/restore integration is provided by `NativeDbTools` (PostgreSQL/MySQL/MariaDB/SQLite
client tools or H2 `SCRIPT`/`RUNSCRIPT`); `Dump / Restore…` is available from a connected
connection's context menu and from **Tools**.
