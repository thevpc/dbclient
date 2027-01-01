# dbclient User Guide

![dbclient SQL editor and result grid](screenshots/sql-editor-results.png)

_Dark theme (`--theme=dark`):_

![dbclient dark theme](screenshots/dark-theme.png)

## Quick start

1. Start dbclient (via Nuts: `nuts net.thevpc.dbclient:dbclient-desktop#1.2.0.0`, or from the
   project build; see the main README).
2. Create a connection with the **+** button in the sidebar or **Welcome → New Connection**.
   Pick a JDBC driver, fill in the URL (or use the Host/Port/Database builder), and save.
   Optional features in the connection dialog:
   - **SSH tunnel**: host/user/port; leave the SSH password blank to use the system OpenSSH
     client (`~/.ssh/config`, keys, ssh-agent, ProxyJump, ed25519). Extra properties such as
     `ssh.jump=bastion`, `ssh.proxyCommand=...`, `ssh.option.*` are honored.
   - **Proxy**: SOCKS5 for direct JDBC and SSH; HTTP CONNECT for SSH tunnels.
   - **Read-only**: blocks destructive statements; **Auto-commit**, isolation level and query
     timeouts can be configured per connection.
3. Right-click a connection in the sidebar to connect, open a SQL editor, **Dump / Restore…**,
   or refresh the schema tree (Tables / Views / Routines / Sequences / Triggers).
4. Type SQL in the editor and run it with **F5** or **Ctrl+Enter**. Results appear below the
   editor; switch result layout via **View → Result Layout** (below / right / tabbed).

## SQL editor

- **Ctrl+Space** — schema- and dialect-aware completion (tables, aliases, columns, CTEs,
  keywords, functions).
- **Shift+F5** — format SQL.
- **Ctrl+E** — explain plan (tree view for supported dialects).
- **Ctrl+F / Ctrl+H** — find / replace (with match case, regex and whole-word options); **Ctrl+G** — go to line.
- **Ctrl+/** — toggle line comment; **Ctrl+D** — duplicate line/selection;
  **Shift+Ctrl+Space** — select current statement.
- Named parameters `:name` and `${name}` prompt for values on run. Use
  **Query → Preview Parameters…** to inspect substituted SQL before executing.
- **Query → Lint SQL** checks unbalanced parentheses/quotes/comments, `SELECT *`, DML without
  `WHERE`, trailing commas, duplicate aliases, `JOIN` without `ON` and dialect mismatches;
  double-click an issue to jump to it.
- Dangerous statements (`DROP/TRUNCATE/ALTER/DELETE/UPDATE`) ask for confirmation unless
  disabled in Settings; read-only connections refuse them.
- **SQL Bookmarks…** (Tools) manages reusable named snippets; the templates popup in the editor
  toolbar inserts built-in patterns and bookmarks.

## Result grid

- Sort by clicking a column header; quick-filter rows with the search box; use the filter icon
  for NULL/empty presets and recent filters; use the edit/filter icon for the **Advanced Filter**
  builder (column + operator + value, AND/OR, regex, comparisons, NULL/empty tests).
- **Group** opens the **Group / Pivot** dialog: group by one or more columns and aggregate
  (COUNT, COUNT DISTINCT, SUM, AVG, MIN, MAX), optionally pivoting values of another column.
  Results open in a new tab.
- Double-click a cell for the value viewer (Text / Hex / JSON pretty / Image).
- Right-click a cell for copy options, FK jump (when the column references another table),
  **Edit row…**, export selected/all rows.
- **Edit Grid** opens a spreadsheet-like batch editor for single-table results; changes are
  staged and saved by primary key (or reverted).
- **Export** chooses format, columns, header, delimiter and NULL text. Built-ins: CSV, TSV,
  JSON, XML, TSON, SQL INSERT, Markdown; Excel via the Excel plugin.

## Data tools

- **Tools → Search Data…** scans all text columns of a connection for a value.
- **Tools → New Table…** creates a table with columns, types, PK, defaults and NULL constraints.
- **Table context menu → Alter table…** renames/drops table, adds/drops/renames columns.
- **Table context menu → Copy table to…** copies a table across connections with column
  mapping and batched transactions.
- **Structure viewer** shows Columns / Indexes / Foreign Keys / Triggers / DDL; views and
  routine/trigger/sequence DDL can be opened from the sidebar context menu.
- **Tools → Dump / Restore…** uses native client tools where available
  (`pg_dump`/`psql`, `mysqldump`/`mysql`/`mariadb-dump`, `sqlite3`) or H2 `SCRIPT`/`RUNSCRIPT`.
- **Tools → Scheduled Tasks…** stores recurring SQL scripts per connection, with enable/disable,
  run-now and a run log.
- **Tools → Driver Manager…** lists driver providers, coordinates, sample URLs, and can test-load
  the driver class or copy coordinates.
- **Tools → Server Manager…** starts/stops embedded H2 TCP/Web/PostgreSQL-wire servers.

## Plugins and catalog

- **Tools → Plugins…** lists loaded plugins, warnings, Maven coordinates, and supports
  enable/disable and hot reload.
- The catalog row shows bundled entries and entries from `plugins.catalog=<path-or-url>`
  (TSV: `id, name, coordinate, category, description`). **Install** adds the coordinate and
  reloads.
- Plugin architecture and legacy PRS migration are described in
  [`docs/PLUGIN_PORTING.md`](PLUGIN_PORTING.md).

## Settings and themes

- **Tools → Settings…**: theme (system / light / dark / high contrast `contrast`), language
  (English, French, German, Dutch, Arabic with RTL layout), font size, tab size, line wrap,
  restore tabs/connections, destructive-statement confirmation, max result rows, query timeout,
  connection pooling, and result layout.
- Font size can also be changed quickly from **View → Increase/Decrease Editor Font**.
- `--theme=<system|light|dark|contrast>`, `--locale=<en|fr|de|nl|ar>`, `--scale=<0.75..3.0>`
  override settings for a single run.

## Keyboard and accessibility

- **Alt+F/E/S/Q/V/T/H** opens the menu bar menus; arrow keys navigate menu items and **Enter**
  activates them.
- **Tab / Shift+Tab** moves through toolbar, sidebar and dialog controls (toolbar actions are
  focusable); **Space/Enter** activates buttons; **Escape** closes every dialog.
- Dialogs have a default action on **Enter** (Connect/Save, Run, Apply, Search, Import, Insert,
  etc.). Tables support arrow-key navigation, multi-select with Shift/Ctrl and sorting via the
  header.
- Tooltips and accessible names are set for icon-only buttons, and the `contrast` theme provides
  a high-contrast dark palette. Arabic locale renders right-to-left layouts.

## Security

- Database and SSH passwords are stored through Nuts `NSecurityManager`. When an OS keychain
  backend is available (KWallet, libsecret, macOS Keychain, Windows DPAPI) Nuts stores secrets
  there; otherwise the encrypted Nuts default agent is used. Legacy `enc:v1` values remain
  readable and are migrated on save.
- Passwords are never passed on command lines for native dump/restore tools; `PGPASSWORD` /
  `MYSQL_PWD` environment variables are used for the child process.
