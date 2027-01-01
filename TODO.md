# dbclient TODO / feature roadmap

Comparison baseline: SQuirreL SQL 5.2 and DBeaver Community 26.3.
Legend: `[ ]` pending, `[~]` partial, `[x]` done.

## P1 — highest impact gaps

### Metadata depth
- [x] Indexes, primary keys, foreign keys, constraints, triggers, sequences and routines in `JdbcSession` metadata API
- [x] Full DDL export: CREATE TABLE + indexes + foreign keys
- [x] Table structure viewer tabs for Columns / Indexes / Foreign Keys / Triggers + DDL
- [x] Schema explorer folders: Tables, Views, Routines, Sequences, Triggers
- [x] DDL actions: Copy DDL, Open DDL in editor, CREATE/DROP/RENAME/CLONE scripts

### Result grid / data editor
- [x] Enhanced cell value viewer: Text, Hex, JSON pretty, Image preview, copy
- [x] Spreadsheet-like multi-row editing for single-table SELECT results (edit cells, track pending changes, Save/Revert)
- [x] Row insert/delete/update via primary keys (already basic; integrate with grid editing)
- [x] Filter history and quick filter presets (recent filters persisted + NULL/empty/non-null presets)
- [x] Foreign-key value navigation (result grid context menu opens referenced row query)

### Data transfer
- [x] Import/export with column selection and format options (CSV delimiter/header/NULL text; import maps columns by header/name)
- [x] JSON result importer (in addition to CSV/TSON/Excel)
- [x] Table-to-table copy across connections (`Copy Table To…`)
- [x] Batch/transaction handling for large transfers (500-row prepared batches + commit/rollback)

### SQL editor
- [x] Query parameters/variables (`:name` / `${name}`) with prompt dialog
- [x] SQL outline / statement navigator (toolbar popup)
- [x] Bookmarks and SQL templates (built-in snippets + named selected-SQL bookmarks)
- [x] Explain plan better visualization (Plan Tree result view tab)
- [x] More robust DB-specific error hints (dialect-aware hint bar in error tabs)

### Security / networking
- [x] Optional OS keychain integration for master secret (implemented in Nuts runtime: KWallet / secret-tool / macOS security / Windows DPAPI, reused by dbclient via NSecurityManager)
- [x] SSH system OpenSSH transport honors ~/.ssh/config/ProxyJump/ProxyCommand; extra args via `ssh.jump`, `ssh.proxyCommand`, `ssh.option.*`
- [x] SOCKS/HTTP proxy UI (`Proxy` row; SOCKS5 for JDBC+SSH, HTTP CONNECT for SSH)
- [x] Per-connection read-only guard / confirm destructive SQL option

## P2 — broader parity

### Metadata editors
- [x] New Table dialog with columns/PK/types/defaults
- [x] Add/drop/rename column and rename/drop table wizards (`Alter Table…`)
- [x] View/trigger/routine DDL where driver metadata exposes it

### Data features
- [x] Grouping/pivot panel in result grid
- [x] Advanced filter builder (column-specific operators, AND/OR)
- [x] Export options dialog (selected columns, header, delimiter, null text, encoding)
- [x] Native dump/restore commands for PostgreSQL/MySQL/H2/SQLite where tools exist
- [x] Scheduled/repeated tasks

### Connectivity / drivers
- [x] Live integration tests for PostgreSQL, MySQL/MariaDB, SQLite, SQL Server, Oracle, Derby, HSQLDB (opt-in via `-Ddbclient.it.<driver>.url`)
- [x] Driver manager dialog (inspect coordinates, test-load, copy class/coordinates)
- [x] Connection pooling option for repeated short-lived sessions
- [x] Connection groups/folders in sidebar

### SQL editor
- [x] CTE/subquery-aware completion and alias completion in nested queries
- [x] SQL snippets/templates manager (`SQL Bookmarks…`)
- [x] Semantic validation/linting (SQL lint dialog with issue jump)
- [x] Multiple result layout modes (right/bottom/tab)
- [x] Parametrized statement preview

## P3 — polish / ecosystem

### Localization / accessibility
- [x] Expand translations to all secondary panels/status messages/tooltips
- [x] Full keyboard navigation audit (focusable toolbar actions, default buttons/Escape handling, shortcut guide)
- [x] High-contrast theme (`contrast` UI theme)

### Platform / release
- [x] CI pipeline (GitHub Actions build + Xvfb UI smoke test; installation/release remains via Nuts)
- [x] Cross-platform packaging checks for desktop launcher hooks (Linux/macOS/Windows launcher install tests)
- [x] More UI smoke/integration tests (Xvfb `DesktopSmokeTest`)
- [x] Documentation screenshots and user guide (`docs/USER_GUIDE.md`, `docs/screenshots/`)

### Plugin ecosystem
- [x] Sample plugins for custom result view, importer/exporter, driver, editor action
- [x] Plugin repository/registry discovery (bundled + configurable TSV catalog)
- [x] Legacy PRS plugin porting guide (`docs/PLUGIN_PORTING.md`)

## Next — usability improvements
- [x] Import preview with column mapping, CSV encoding selection and duplicate mapping validation
- [x] Result column statistics dialog (counts, nulls, distinct, min/max, sum/avg) with copy
- [x] Export encoding option (CSV/TSV/JSON/XML/TSON/SQL) with UI selector
- [x] Table data comparison across tables/connections (added/removed/changed diff result)
- [x] JSON/TSON import preview and column mapping
- [x] Export full schema DDL script (tables, views, sequences, routines, triggers)
- [x] XML import preview, mapping and generic row/record layout support
- [x] Show/hide result grid columns at runtime
- [x] Execute current SQL statement at cursor (Ctrl+Shift+Enter / F9)
- [x] Schema comparison across connections (missing/extra objects, column type/nullability/PK/default diffs)
- [x] Saved named filter presets with management dialog
- [x] Data search match modes (contains/exact/starts/ends), escaped wildcards and open filtered query
- [x] Query history copy SQL and delete individual entries
- [x] Create/drop index dialog and index DDL generation
- [x] Filter result rows by or excluding the selected cell value
- [x] Create/drop foreign key dialog and foreign-key DDL generation
- [x] Delete selected result rows by primary key in a transaction
- [x] ER-style schema diagram with zoom and PNG export
- [x] Value distribution dialog with counts, percentages and TSV copy
- [x] Database object search across tables, views, columns, routines, sequences and triggers
- [x] SQL editor go-to-line command (Ctrl+G)
- [x] Import from clipboard (load clipboard text as CSV/JSON/XML/TSON input)
- [x] Duplicate selected result row into insert dialog with prefilled values
- [x] SQL editor regex and whole-word find/replace options
- [x] Connection profile export/import (JSON/TSON, optional passwords)
- [x] Save result as a new database table (create/drop/replace + batched insert)
- [x] Runtime editor line-wrap toggle from View menu/settings
- [x] Row-number header in result grid with filter/sort updates
- [x] Open data search hits as result grid
- [x] Bar chart visualization dialog with aggregation and PNG export
- [x] Query history export through result exporters (selected columns/formats/encoding)
- [x] Duplicate saved connection (copies all settings, secrets and group)
- [x] Copy table with optional WHERE row filter
- [x] Copy selected/all result rows as CSV
