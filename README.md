# dbclient — modern SQL Workbench for Nuts (NAF)

`dbclient` is a modern JDBC database client built as a **Nuts Application Framework (NAF)** desktop app and migrated to **Java 25**. It replaces the legacy NetBeans/PRS plugin manager with a Nuts-native micro-kernel based on `NClassLoader` + `NServiceLoader`.

![status](https://img.shields.io/badge/Java-25-blue) ![NAF](https://img.shields.io/badge/Nuts-NAF-1.2.0-blue)

## Highlights

### Modern UI/UX
- FlatLaf-based **Graphite (dark)** / **Paper (light)** themes with live switching, system theme detection and HiDPI scaling.
- Clean workspace layout: connection sidebar with lazy schema explorer, tabbed query workspaces, welcome/home tab, global toolbar, menu bar and status bar.
- **SQL editor** based on RSyntaxTextArea with SQL syntax highlighting, code folding, bracket matching, line numbers, autocomplete (keywords/functions/schema tables/columns), find & replace (`Ctrl+F` / `Ctrl+H`), formatter (`Shift+Ctrl+F`), explain plan (`Ctrl+E`) and configurable font/tab size/wrap.
- **Result grid** with sorting, row filtering, multi-cell/click copy, full cell viewer, inline row editor (using table primary keys), load-more paging, NULL/bytes display and selected-rows or full-result export to CSV/TSV/JSON/SQL INSERT (plus Markdown/Excel via plugins).
- **Async query execution** with cancellation, per-statement result tabs, inline error panels, execution summary, full query history browser and recent SQL files menu.
- **Data tools**: search text across all tables/columns, generic plugin-based import (CSV built-in, Excel via plugin) with header/delimiter/NULL options, insert-row dialog, table structure viewer, explorer SQL generators (SELECT / INSERT / CREATE DDL), embedded H2 TCP server + web console manager.
- Connection dialog with driver presets, host/port/database URL builder, connection tester, auto-commit/read-only options and saved connections.
- Passwords are encrypted at rest with AES-GCM using a per-user key file (`dbclient.properties.key`, mode 0600).
- Plugin manager showing built-in and external plugins, their Maven coordinate source, warnings, add/remove coordinates and **hot reload** without restarting.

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
--theme=<system|light|dark>  UI theme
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

Legacy sources, old plugin descriptors and old runtime folders were removed from the repository (preserved in git history). Old PRS `plugin.xml` plugins should be ported to the new `DbClientPlugin` SPI; the `examples/` modules are complete templates.
