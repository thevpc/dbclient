package net.thevpc.dbclient.desktop;

import com.formdev.flatlaf.FlatClientProperties;
import net.thevpc.dbclient.core.DbClientException;
import net.thevpc.dbclient.core.DbClientInfo;
import net.thevpc.dbclient.core.DbPaths;
import net.thevpc.dbclient.core.config.DbConfig;
import net.thevpc.dbclient.core.model.DbConnectionInfo;
import net.thevpc.dbclient.core.model.DbQueryHistoryEntry;
import net.thevpc.dbclient.core.plugin.DbClientRegistry;
import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.core.session.QueryResultSet;
import net.thevpc.dbclient.core.session.TableInfo;
import net.thevpc.dbclient.core.spi.DbDriverProvider;
import net.thevpc.dbclient.core.spi.DbResultExporter;
import net.thevpc.dbclient.desktop.api.DbActionContext;
import net.thevpc.dbclient.desktop.api.DbShell;
import net.thevpc.dbclient.desktop.api.DbWorkspaceAction;
import net.thevpc.dbclient.desktop.ui.ConnectionDialog;
import net.thevpc.dbclient.desktop.ui.CreateTableDialog;
import net.thevpc.dbclient.desktop.ui.ConnectionSidebar;
import net.thevpc.dbclient.desktop.ui.DbFonts;
import net.thevpc.dbclient.desktop.ui.DbI18n;
import net.thevpc.dbclient.desktop.ui.DbIcons;
import net.thevpc.dbclient.desktop.ui.DbTheme;
import net.thevpc.dbclient.desktop.ui.DbUi;
import net.thevpc.dbclient.desktop.ui.DriverManagerDialog;
import net.thevpc.dbclient.desktop.ui.DumpRestoreDialog;
import net.thevpc.dbclient.desktop.ui.ExportOptionsDialog;
import net.thevpc.dbclient.desktop.ui.DataSearchDialog;
import net.thevpc.dbclient.desktop.ui.HistoryDialog;
import net.thevpc.dbclient.desktop.ui.ImportDataDialog;
import net.thevpc.dbclient.desktop.ui.PluginsDialog;
import net.thevpc.dbclient.desktop.ui.ServerManagerDialog;
import net.thevpc.dbclient.desktop.ui.ScheduledTasksDialog;
import net.thevpc.dbclient.desktop.ui.SchemaSearchDialog;
import net.thevpc.dbclient.desktop.ui.SqlBookmarksDialog;
import net.thevpc.dbclient.desktop.ui.SettingsDialog;
import net.thevpc.dbclient.desktop.ui.SqlEditorPanel;
import net.thevpc.dbclient.desktop.ui.WelcomePanel;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JRadioButtonMenuItem;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Main dbclient window: connection sidebar, SQL editor tabs, menus and status bar. */
public final class DbMainFrame extends JFrame implements DbShell {
    private static final DateTimeFormatter FILE_TS = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private static final Set<DbMainFrame> OPEN_WINDOWS = ConcurrentHashMap.newKeySet();

    private final DbClientKernel kernel;
    private final DbConfig config;
    private final SessionManager sessions;
    private final ConnectionSidebar sidebar;
    private final JTabbedPane tabs = new JTabbedPane();
    private final WelcomePanel welcome;
    private final JSplitPane split;
    private final JLabel statusLabel = new JLabel(DbI18n.tr("Ready"));
    private final JLabel statusRight = new JLabel();
    private final Map<SqlEditorPanel, TabHeader> headers = new HashMap<>();
    private final Runnable themeListener = this::onThemeChanged;
    private final List<JRadioButtonMenuItem> themeItems = new ArrayList<>();
    private JCheckBoxMenuItem sidebarItem;
    private JButton themeButton;
    private int querySeq;
    private String activeConnectionId;

    public DbMainFrame(DbClientKernel kernel, DbStartupOptions opts) {
        this(kernel, opts, true);
    }

    public DbMainFrame(DbClientKernel kernel, DbStartupOptions opts, boolean restoreSavedTabs) {
        super(DbClientInfo.TITLE);
        this.kernel = kernel;
        this.config = kernel.config();
        this.sessions = new SessionManager(kernel.driverManager());
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        setMinimumSize(new Dimension(980, 620));
        try {
            setIconImage(buildIcon());
        } catch (Throwable ignored) {
        }

        this.welcome = new WelcomePanel(kernel,
                () -> openConnectionDialog(null),
                () -> openSqlEditor(null, "", (DbConnectionInfo) null),
                c -> connectAsync(c.id()),
                (history, connection) -> {
                    if (connection != null) {
                        openSqlEditorForConnection(connection, history.sql());
                    } else {
                        openSqlEditor(null, history.sql(), (DbConnectionInfo) null);
                    }
                });

        this.sidebar = new ConnectionSidebar(this);
        tabs.setBorder(BorderFactory.createEmptyBorder());
        tabs.setTabLayoutPolicy(JTabbedPane.SCROLL_TAB_LAYOUT);
        tabs.putClientProperty(FlatClientProperties.TABBED_PANE_TAB_HEIGHT, 34);
        tabs.putClientProperty(FlatClientProperties.TABBED_PANE_SHOW_TAB_SEPARATORS, true);
        tabs.addTab("Welcome", DbIcons.of(DbIcons.Kind.HOME, 14), welcome);
        tabs.setTabComponentAt(0, new TabHeader("Welcome", DbIcons.Kind.HOME, (Runnable) null));
        tabs.setToolTipTextAt(0, "Start page, recent connections and query history");

        this.split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, sidebar, tabs);
        split.setDividerSize(5);
        split.setContinuousLayout(true);
        split.setResizeWeight(0);
        split.setBorder(BorderFactory.createEmptyBorder());
        split.setBackground(DbTheme.canvas());
        split.setDividerLocation(config.sidebarWidth());
        if (!config.sidebarVisible()) {
            sidebar.setVisible(false);
            split.setDividerLocation(0);
        }

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(DbTheme.canvas());
        root.add(buildToolbar(), BorderLayout.NORTH);
        root.add(split, BorderLayout.CENTER);
        root.add(buildStatusBar(), BorderLayout.SOUTH);
        setContentPane(root);
        setJMenuBar(buildMenuBar());
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_W, menuMask()), "dbclient.closeTab");
        getRootPane().getActionMap().put("dbclient.closeTab", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                closeActiveEditor();
            }
        });

        DbI18n.applyOrientation(getRootPane());
        restoreWindowState(config.windowState());
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                closeApplication();
            }
        });
        DbTheme.addChangeListener(themeListener);
        updateStatusRight();
        applyStartupOptions(opts);
        boolean hasStartupFile = opts != null
                && ((opts.file != null && !opts.file.isBlank()) || (opts.positional != null && !opts.positional.isBlank()));
        if (restoreSavedTabs && config.restoreTabs() && !hasStartupFile) {
            SwingUtilities.invokeLater(this::restoreOpenTabs);
        }
        if (restoreSavedTabs && config.restoreConnections()) {
            SwingUtilities.invokeLater(this::restoreOpenConnections);
        }
        OPEN_WINDOWS.add(this);
    }

    private void openNewWindow() {
        DbMainFrame frame = new DbMainFrame(kernel, new DbStartupOptions(), false);
        frame.setVisible(true);
    }

    private void restoreOpenConnections() {
        for (String id : config.openConnectionIds()) {
            if (config.connection(id) != null && !sessions.isOpen(id)) {
                connectAsync(id);
            }
        }
    }

    private void restoreOpenTabs() {
        List<DbConfig.OpenTab> saved = config.loadOpenTabs();
        for (DbConfig.OpenTab tab : saved) {
            Path path = tab.filePath() == null || tab.filePath().isBlank() ? null : Path.of(tab.filePath());
            DbConnectionInfo connection = tab.connectionId() == null || tab.connectionId().isBlank()
                    ? null : config.connection(tab.connectionId());
            addEditor(tab.title(), tab.sql(), path, connection);
        }
        if (!saved.isEmpty()) {
            status("Restored " + saved.size() + " tab(s)");
        }
    }

    public DbClientKernel kernel() {
        return kernel;
    }

    public SessionManager sessions() {
        return sessions;
    }

    @Override
    public DbConfig config() {
        return config;
    }

    @Override
    public DbClientRegistry registry() {
        return kernel.registry();
    }

    @Override
    public Component window() {
        return this;
    }

    private JComponent buildToolbar() {
        JPanel bar = new JPanel(new BorderLayout());
        bar.setBackground(DbTheme.surface());
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, DbTheme.border()),
                BorderFactory.createEmptyBorder(7, 10, 7, 10)));
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        left.setOpaque(false);
        JButton newConn = DbUi.accent(DbUi.button("Connection", DbIcons.Kind.PLUS, "New connection (Ctrl+N)", () -> openConnectionDialog(null)));
        JButton newEditor = DbUi.button("SQL Editor", DbIcons.Kind.QUERY, "New SQL editor (Ctrl+T)", () -> openSqlEditor(null, "", (DbConnectionInfo) null));
        JButton open = DbUi.iconButton(DbIcons.Kind.OPEN, "Open SQL file (Ctrl+O)", this::chooseOpenFile);
        JButton save = DbUi.iconButton(DbIcons.Kind.SAVE, "Save SQL file (Ctrl+S)", this::saveActiveEditor);
        JButton refresh = DbUi.iconButton(DbIcons.Kind.REFRESH, "Refresh connections and schema", this::refreshConnections);
        left.add(newConn);
        left.add(newEditor);
        left.add(Box.createHorizontalStrut(4));
        left.add(open);
        left.add(save);
        left.add(refresh);
        bar.add(left, BorderLayout.WEST);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        right.setOpaque(false);
        JButton plugins = DbUi.smallButton("Plugins", DbIcons.Kind.PLUG, "Manage plugins", () -> new PluginsDialog(this, kernel, this::onPluginsReloaded).setVisible(true));
        JButton settings = DbUi.smallButton("Settings", DbIcons.Kind.SETTINGS, "Preferences", this::openSettings);
        themeButton = DbUi.smallIconButton(DbIcons.Kind.MOON, "Toggle light / dark theme", this::toggleTheme);
        right.add(plugins);
        right.add(settings);
        right.add(themeButton);
        bar.add(right, BorderLayout.EAST);
        return bar;
    }

    private JComponent buildStatusBar() {
        JPanel bar = new JPanel(new BorderLayout());
        bar.setBackground(DbTheme.surface());
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, DbTheme.border()),
                BorderFactory.createEmptyBorder(4, 10, 4, 10)));
        statusLabel.setFont(DbFonts.ui(Font.PLAIN, 11.5f));
        statusLabel.setForeground(DbTheme.textMuted());
        statusRight.setFont(DbFonts.ui(Font.PLAIN, 11.5f));
        statusRight.setForeground(DbTheme.textMuted());
        bar.add(statusLabel, BorderLayout.WEST);
        bar.add(statusRight, BorderLayout.EAST);
        return bar;
    }

    private JMenuBar buildMenuBar() {
        JMenuBar bar = new JMenuBar();
        bar.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, DbTheme.border()));

        JMenu file = new JMenu(DbI18n.tr("File"));
        file.setMnemonic('F');
        addItem(file, "New Connection…", DbIcons.Kind.PLUS, KeyStroke.getKeyStroke(KeyEvent.VK_N, menuMask()), () -> openConnectionDialog(null));
        addItem(file, "New SQL Editor", DbIcons.Kind.QUERY, KeyStroke.getKeyStroke(KeyEvent.VK_T, menuMask()), () -> openSqlEditor(null, "", (DbConnectionInfo) null));
        addItem(file, "Open SQL File…", DbIcons.Kind.OPEN, KeyStroke.getKeyStroke(KeyEvent.VK_O, menuMask()), this::chooseOpenFile);
        JMenu recentMenu = new JMenu("Recent Files");
        recentMenu.setIcon(DbIcons.of(DbIcons.Kind.HISTORY, 14));
        recentMenu.addMenuListener(new javax.swing.event.MenuListener() {
            @Override
            public void menuSelected(javax.swing.event.MenuEvent e) {
                recentMenu.removeAll();
                List<String> recent = config.recentFiles();
                if (recent.isEmpty()) {
                    JMenuItem empty = new JMenuItem(DbI18n.tr("No recent files"));
                    empty.setEnabled(false);
                    recentMenu.add(empty);
                    return;
                }
                for (String path : recent) {
                    JMenuItem item = new JMenuItem(Path.of(path).getFileName().toString());
                    item.setToolTipText(path);
                    item.addActionListener(ev -> {
                        Path p = Path.of(path);
                        if (Files.isRegularFile(p)) {
                            openFile(p);
                        } else {
                            status("File no longer exists: " + path);
                        }
                    });
                    recentMenu.add(item);
                }
                recentMenu.addSeparator();
                JMenuItem clear = new JMenuItem(DbI18n.tr("Clear Recent Files"));
                clear.addActionListener(ev -> config.clearRecentFiles());
                recentMenu.add(clear);
            }

            @Override
            public void menuDeselected(javax.swing.event.MenuEvent e) {
            }

            @Override
            public void menuCanceled(javax.swing.event.MenuEvent e) {
            }
        });
        file.add(recentMenu);
        file.addSeparator();
        addItem(file, "Save", DbIcons.Kind.SAVE, KeyStroke.getKeyStroke(KeyEvent.VK_S, menuMask()), this::saveActiveEditor);
        addItem(file, "Save As…", DbIcons.Kind.SAVE, KeyStroke.getKeyStroke(KeyEvent.VK_S, menuMask() | InputEvent.SHIFT_DOWN_MASK), this::saveActiveEditorAs);
        file.addSeparator();
        addItem(file, "Import Connections…", DbIcons.Kind.OPEN, null, this::importConnections);
        addItem(file, "Export Connections…", DbIcons.Kind.EXPORT, null, this::exportConnections);
        file.addSeparator();
        addItem(file, "Export Result…", DbIcons.Kind.EXPORT, null, this::exportActiveResult);
        file.addSeparator();
        addItem(file, "New Window", DbIcons.Kind.WINDOW, KeyStroke.getKeyStroke(KeyEvent.VK_N, menuMask() | InputEvent.SHIFT_DOWN_MASK), this::openNewWindow);
        addItem(file, "Exit", DbIcons.Kind.CLOSE, KeyStroke.getKeyStroke(KeyEvent.VK_Q, menuMask()), this::closeApplication);
        bar.add(file);

        JMenu edit = new JMenu(DbI18n.tr("Edit"));
        edit.setMnemonic('E');
        addItem(edit, "Undo", null, KeyStroke.getKeyStroke(KeyEvent.VK_Z, menuMask()), () -> withEditor(SqlEditorPanel::undo));
        addItem(edit, "Redo", null, KeyStroke.getKeyStroke(KeyEvent.VK_Y, menuMask()), () -> withEditor(SqlEditorPanel::redo));
        edit.addSeparator();
        addItem(edit, "Cut", null, KeyStroke.getKeyStroke(KeyEvent.VK_X, menuMask()), () -> withEditor(SqlEditorPanel::cut));
        addItem(edit, "Copy", null, KeyStroke.getKeyStroke(KeyEvent.VK_C, menuMask()), () -> withEditor(SqlEditorPanel::copy));
        addItem(edit, "Paste", null, KeyStroke.getKeyStroke(KeyEvent.VK_V, menuMask()), () -> withEditor(SqlEditorPanel::paste));
        addItem(edit, "Select All", null, KeyStroke.getKeyStroke(KeyEvent.VK_A, menuMask()), () -> withEditor(SqlEditorPanel::selectAll));
        edit.addSeparator();
        addItem(edit, "Find…", DbIcons.Kind.SEARCH, KeyStroke.getKeyStroke(KeyEvent.VK_F, menuMask()), () -> withEditor(e -> e.showFindBar(false)));
        addItem(edit, "Go to Line…", DbIcons.Kind.CODE, KeyStroke.getKeyStroke(KeyEvent.VK_G, menuMask()), () -> withEditor(SqlEditorPanel::goToLine));
        addItem(edit, "Replace…", DbIcons.Kind.EDIT, KeyStroke.getKeyStroke(KeyEvent.VK_H, menuMask()), () -> withEditor(e -> e.showFindBar(true)));
        addItem(edit, "Find Next", null, KeyStroke.getKeyStroke(KeyEvent.VK_F3, 0), () -> withEditor(SqlEditorPanel::findNext));
        addItem(edit, "Find Previous", null, KeyStroke.getKeyStroke(KeyEvent.VK_F3, InputEvent.SHIFT_DOWN_MASK), () -> withEditor(SqlEditorPanel::findPrevious));
        edit.addSeparator();
        addItem(edit, "Format SQL", DbIcons.Kind.FORMAT, KeyStroke.getKeyStroke(KeyEvent.VK_F, menuMask() | InputEvent.SHIFT_DOWN_MASK), () -> withEditor(SqlEditorPanel::formatSql));
        edit.addSeparator();
        addItem(edit, "Toggle Comment", DbIcons.Kind.CODE, KeyStroke.getKeyStroke(KeyEvent.VK_SLASH, menuMask()), () -> withEditor(SqlEditorPanel::toggleComment));
        addItem(edit, "Duplicate Line / Selection", DbIcons.Kind.COPY, KeyStroke.getKeyStroke(KeyEvent.VK_D, menuMask()), () -> withEditor(SqlEditorPanel::duplicateLineOrSelection));
        addItem(edit, "Delete Line", DbIcons.Kind.DELETE, KeyStroke.getKeyStroke(KeyEvent.VK_DELETE, InputEvent.SHIFT_DOWN_MASK), () -> withEditor(SqlEditorPanel::deleteLine));
        addItem(edit, "Select Line", null, KeyStroke.getKeyStroke(KeyEvent.VK_L, menuMask()), () -> withEditor(SqlEditorPanel::selectLine));
        addItem(edit, "Select Statement", null, KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, menuMask() | InputEvent.SHIFT_DOWN_MASK), () -> withEditor(SqlEditorPanel::selectStatement));
        addItem(edit, "Add Selection to SQL Bookmarks…", DbIcons.Kind.HISTORY, null, () -> withEditor(SqlEditorPanel::addSelectionBookmark));
        bar.add(edit);

        JMenu session = new JMenu(DbI18n.tr("Session"));
        session.setMnemonic('S');
        addItem(session, "Connect", DbIcons.Kind.CONNECTION, null, () -> {
            DbConnectionInfo c = selectedOrActiveConnection();
            if (c == null) {
                openConnectionDialog(null);
            } else if (sessions.isOpen(c.id())) {
                status(c.name() + " is already connected");
            } else {
                connectAsync(c.id());
            }
        });
        addItem(session, "Disconnect", DbIcons.Kind.DISCONNECT, null, () -> {
            DbConnectionInfo c = selectedOrActiveConnection();
            if (c != null && sessions.isOpen(c.id())) {
                disconnectConnection(c.id());
            }
        });
        addItem(session, "Edit Connection…", DbIcons.Kind.EDIT, null, () -> {
            DbConnectionInfo c = selectedOrActiveConnection();
            if (c != null) {
                openConnectionDialog(c);
            }
        });
        session.addSeparator();
        addItem(session, "New SQL Editor", DbIcons.Kind.QUERY, null, () -> {
            DbConnectionInfo c = selectedOrActiveConnection();
            if (c != null) {
                openSqlEditorForConnection(c, "");
            } else {
                openSqlEditor(null, "", (DbConnectionInfo) null);
            }
        });
        addItem(session, "Refresh Connections", DbIcons.Kind.REFRESH, null, this::refreshConnections);
        session.addSeparator();
        addItem(session, "Delete Connection", DbIcons.Kind.DELETE, null, () -> {
            DbConnectionInfo c = selectedOrActiveConnection();
            if (c != null) {
                deleteConnection(c);
            }
        });
        bar.add(session);

        JMenu query = new JMenu(DbI18n.tr("Query"));
        query.setMnemonic('Q');
        addItem(query, "Run", DbIcons.Kind.PLAY, KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0), () -> withEditor(SqlEditorPanel::run));
        addItem(query, "Run Statement", DbIcons.Kind.CODE, KeyStroke.getKeyStroke(KeyEvent.VK_ENTER,
                InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK), () -> withEditor(SqlEditorPanel::runStatement));
        addItem(query, "Run Selection", DbIcons.Kind.QUERY, KeyStroke.getKeyStroke(KeyEvent.VK_F5, InputEvent.SHIFT_DOWN_MASK), () -> withEditor(SqlEditorPanel::runSelection));
        addItem(query, "Stop", DbIcons.Kind.STOP, null, () -> withEditor(SqlEditorPanel::stop));
        addItem(query, "Explain Plan", DbIcons.Kind.INFO, KeyStroke.getKeyStroke(KeyEvent.VK_E, menuMask()), () -> withEditor(SqlEditorPanel::explain));
        query.addSeparator();
        addItem(query, "Format SQL", DbIcons.Kind.FORMAT, KeyStroke.getKeyStroke(KeyEvent.VK_F, menuMask() | InputEvent.SHIFT_DOWN_MASK), () -> withEditor(SqlEditorPanel::formatSql));
        addItem(query, "Lint SQL", DbIcons.Kind.CHECK, null, () -> withEditor(SqlEditorPanel::lintSql));
        addItem(query, "Preview Parameters…", DbIcons.Kind.SEARCH, null, () -> withEditor(SqlEditorPanel::previewParameters));
        addItem(query, "Commit", DbIcons.Kind.COMMIT, null, () -> withEditor(SqlEditorPanel::commit));
        addItem(query, "Rollback", DbIcons.Kind.ROLLBACK, null, () -> withEditor(SqlEditorPanel::rollback));
        bar.add(query);

        JMenu view = new JMenu(DbI18n.tr("View"));
        view.setMnemonic('V');
        ButtonGroup themeGroup = new ButtonGroup();
        for (String t : new String[]{"system", "light", "dark", "contrast"}) {
            JRadioButtonMenuItem item = new JRadioButtonMenuItem(DbI18n.tr(switch (t) {
                case "dark" -> "Dark theme";
                case "light" -> "Light theme";
                case "contrast" -> "High contrast theme";
                default -> "Follow system theme";
            }));
            item.setIcon(DbIcons.of(t.equals("dark") ? DbIcons.Kind.MOON : t.equals("light") ? DbIcons.Kind.SUN : DbIcons.Kind.THEME, 14));
            item.addActionListener(e -> applyThemePreference(t));
            themeGroup.add(item);
            themeItems.add(item);
            view.add(item);
        }
        JMenu layoutMenu = new JMenu(DbI18n.tr("Result Layout"));
        layoutMenu.setIcon(DbIcons.of(DbIcons.Kind.ROWS, 14));
        ButtonGroup layoutGroup = new ButtonGroup();
        for (String l : new String[]{"bottom", "right", "tabs"}) {
            JRadioButtonMenuItem item = new JRadioButtonMenuItem(DbI18n.tr(switch (l) {
                case "right" -> "Right of editor";
                case "tabs" -> "Tabbed with editor";
                default -> "Below editor";
            }));
            item.setSelected(config.resultLayout().equals(l));
            item.addActionListener(e -> {
                config.resultLayout(l);
                for (SqlEditorPanel p : headers.keySet()) {
                    p.applyResultLayout();
                }
                status("Result layout: " + l);
            });
            layoutGroup.add(item);
            layoutMenu.add(item);
        }
        view.add(layoutMenu);
        view.addSeparator();
        JCheckBoxMenuItem wrapItem = new JCheckBoxMenuItem(DbI18n.tr("Wrap Long Lines"));
        wrapItem.setSelected(config.editorLineWrap());
        wrapItem.addActionListener(e -> {
            config.editorLineWrap(wrapItem.isSelected());
            for (SqlEditorPanel p : headers.keySet()) {
                p.setLineWrap(wrapItem.isSelected());
            }
            status("Line wrap: " + (wrapItem.isSelected() ? "on" : "off"));
        });
        view.add(wrapItem);
        view.addSeparator();
        sidebarItem = new JCheckBoxMenuItem("Show Sidebar");
        sidebarItem.setSelected(config.sidebarVisible());
        sidebarItem.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_B, menuMask()));
        sidebarItem.addActionListener(e -> setSidebarVisible(sidebarItem.isSelected()));
        view.add(sidebarItem);
        view.addSeparator();
        addItem(view, "Query History…", DbIcons.Kind.HISTORY, KeyStroke.getKeyStroke(KeyEvent.VK_H, menuMask() | InputEvent.SHIFT_DOWN_MASK), this::showHistory);
        view.addSeparator();
        addItem(view, "Increase Editor Font", null, KeyStroke.getKeyStroke(KeyEvent.VK_EQUALS, menuMask()), () -> changeFontSize(1));
        addItem(view, "Decrease Editor Font", null, KeyStroke.getKeyStroke(KeyEvent.VK_MINUS, menuMask()), () -> changeFontSize(-1));
        addItem(view, "Reset Editor Font", null, null, () -> {
            config.editorFontSize(13);
            DbTheme.apply(config.theme(), config.uiScale(), this);
        });
        bar.add(view);

        JMenu tools = new JMenu(DbI18n.tr("Tools"));
        tools.setMnemonic('T');
        addItem(tools, "New Table…", DbIcons.Kind.TABLE, null, this::showCreateTable);
        addItem(tools, "SQL Bookmarks…", DbIcons.Kind.HISTORY, null, () -> new SqlBookmarksDialog(this, config).setVisible(true));
        addItem(tools, "Scheduled Tasks…", DbIcons.Kind.PLAY, null, () -> new ScheduledTasksDialog(this, kernel).setVisible(true));
        addItem(tools, "Search Data…", DbIcons.Kind.SEARCH, KeyStroke.getKeyStroke(KeyEvent.VK_F, menuMask() | InputEvent.ALT_DOWN_MASK), this::showDataSearch);
        addItem(tools, "Find Database Object…", DbIcons.Kind.SEARCH, null, this::showSchemaSearch);
        addItem(tools, "Import Data…", DbIcons.Kind.EXPORT, null, this::showImportData);
        addItem(tools, "Dump / Restore…", DbIcons.Kind.EXPORT, null, this::showDumpRestore);
        addItem(tools, "Driver Manager…", DbIcons.Kind.DATABASE, null, () -> new DriverManagerDialog(this, kernel).setVisible(true));
        addItem(tools, "Server Manager…", DbIcons.Kind.CONNECTION, null, () -> new ServerManagerDialog(this).setVisible(true));
        tools.addSeparator();
        addItem(tools, "Plugins…", DbIcons.Kind.PLUG, null, () -> new PluginsDialog(this, kernel, this::onPluginsReloaded).setVisible(true));
        addItem(tools, "Settings…", DbIcons.Kind.SETTINGS, KeyStroke.getKeyStroke(KeyEvent.VK_COMMA, menuMask()), this::openSettings);
        List<DbWorkspaceAction> pluginActions = kernel.registry().extensions(DbWorkspaceAction.class);
        if (!pluginActions.isEmpty()) {
            tools.addSeparator();
            for (DbWorkspaceAction action : pluginActions) {
                JMenuItem item = new JMenuItem(DbI18n.tr(action.label()));
                item.setIcon(DbIcons.byKey(action.iconKey(), 14));
                if (!action.description().isBlank()) {
                    item.setToolTipText(action.description());
                }
                item.addActionListener(e -> {
                    DbActionContext ctx = activeActionContext();
                    if (action.isEnabled(ctx)) {
                        try {
                            action.run(ctx);
                        } catch (RuntimeException ex) {
                            showError("Plugin action failed", action.label(), ex);
                        }
                    } else {
                        status(action.label() + " is not available in the current context");
                    }
                });
                tools.add(item);
            }
        }
        tools.addSeparator();
        addItem(tools, "Clear Query History", DbIcons.Kind.HISTORY, null, () -> {
            if (DbUi.confirm(this, "Clear history", "Clear all recorded SQL queries?")) {
                config.clearHistory();
                refreshResources();
                status("Query history cleared");
            }
        });
        bar.add(tools);

        JMenu help = new JMenu(DbI18n.tr("Help"));
        help.setMnemonic('H');
        addItem(help, "Keyboard Shortcuts", DbIcons.Kind.INFO, null, this::showShortcuts);
        addItem(help, "About dbclient", DbIcons.Kind.INFO, null, this::showAbout);
        bar.add(help);
        return bar;
    }

    private static int menuMask() {
        return Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
    }

    private static void addItem(JMenu menu, String text, DbIcons.Kind icon, KeyStroke accel, Runnable action) {
        JMenuItem item = new JMenuItem(DbI18n.tr(text));
        if (icon != null) {
            item.setIcon(DbIcons.of(icon, 14));
        }
        if (accel != null) {
            item.setAccelerator(accel);
        }
        item.addActionListener(e -> action.run());
        menu.add(item);
    }

    private void withEditor(java.util.function.Consumer<SqlEditorPanel> action) {
        SqlEditorPanel editor = activeEditor();
        if (editor == null) {
            status("Open a SQL editor tab first");
            return;
        }
        action.accept(editor);
    }

    private SqlEditorPanel activeEditor() {
        Component c = tabs.getSelectedComponent();
        return c instanceof SqlEditorPanel p ? p : null;
    }

    private DbConnectionInfo selectedOrActiveConnection() {
        DbConnectionInfo selected = sidebar.selectedConnectionInfo();
        if (selected != null) {
            return config.connection(selected.id());
        }
        SqlEditorPanel editor = activeEditor();
        if (editor != null && editor.selectedConnectionId() != null) {
            return config.connection(editor.selectedConnectionId());
        }
        if (activeConnectionId != null) {
            return config.connection(activeConnectionId);
        }
        if (!config.lastConnectionId().isBlank()) {
            return config.connection(config.lastConnectionId());
        }
        return config.connections().isEmpty() ? null : config.connections().get(0);
    }

    private void applyStartupOptions(DbStartupOptions opts) {
        if (opts == null) {
            return;
        }
        String file = opts.file != null && !opts.file.isBlank() ? opts.file : opts.positional;
        if (file != null && !file.isBlank()) {
            Path p = Path.of(file);
            if (Files.isRegularFile(p)) {
                openFile(p);
            } else if (opts.file != null) {
                status("SQL file not found: " + file);
            }
        }
        if (opts.connection != null && !opts.connection.isBlank()) {
            SwingUtilities.invokeLater(() -> {
                for (DbConnectionInfo c : config.connections()) {
                    if (c.id().equalsIgnoreCase(opts.connection) || c.name().equalsIgnoreCase(opts.connection)) {
                        connectAsync(c.id());
                        return;
                    }
                }
                status("Connection not found: " + opts.connection);
            });
        }
    }

    @Override
    public void status(String message) {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(() -> status(message));
            return;
        }
        statusLabel.setText(message == null ? "" : message);
    }

    private void updateStatusRight() {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(this::updateStatusRight);
            return;
        }
        statusRight.setText("Connected " + sessions.all().size() + "/" + config.connections().size()
                + "  ·  " + kernel.pluginCount() + " plugins");
    }

    @Override
    public void showError(String title, String message, Throwable t) {
        if (t != null) {
            DbUi.showError(this, title, t);
        } else {
            DbUi.showError(this, title, message);
        }
    }

    @Override
    public void showInfo(String title, String message) {
        DbUi.showInfo(this, title, message);
    }

    @Override
    public boolean confirm(String title, String message) {
        return DbUi.confirm(this, title, message);
    }

    @Override
    public void refreshConnections() {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(this::refreshConnections);
            return;
        }
        sidebar.refresh();
        for (SqlEditorPanel p : headers.keySet()) {
            p.refreshConnections();
        }
        welcome.refresh();
        updateStatusRight();
    }

    @Override
    public void refreshResources() {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(this::refreshResources);
            return;
        }
        welcome.refresh();
        updateStatusRight();
    }

    public void sidebarSelectionChanged(DbConnectionInfo info) {
        if (info != null) {
            activeConnectionId = info.id();
        }
    }

    @Override
    public void openSqlEditor(String title, String sql, JdbcSession session) {
        openSqlEditor(title, sql, session == null ? null : session.info());
    }

    @Override
    public void openSqlEditor(String title, String sql, DbConnectionInfo connection) {
        addEditor(title, sql, null, connection);
    }

    public void openSqlEditorForConnection(DbConnectionInfo info, String sql) {
        addEditor(null, sql, null, info);
    }

    public SqlEditorPanel addEditor(String title, String sql, Path file, DbConnectionInfo connection) {
        if (!SwingUtilities.isEventDispatchThread()) {
            final String t = title;
            final DbConnectionInfo c = connection;
            final String s = sql;
            SwingUtilities.invokeLater(() -> addEditor(t, s, file, c));
            return null;
        }
        String display = title;
        if (display == null || display.isBlank() || display.equalsIgnoreCase("Query")) {
            display = "Query " + (++querySeq);
        }
        String connectionId = connection != null ? connection.id()
                : (activeConnectionId != null ? activeConnectionId : config.lastConnectionId());
        SqlEditorPanel panel = new SqlEditorPanel(this, display, sql == null ? "" : sql, file, connectionId);
        TabHeader header = new TabHeader(panel.displayTitle(), DbIcons.Kind.QUERY, panel);
        panel.setOnStateChanged(() -> {
            header.updateTitle();
            int idx = tabs.indexOfComponent(panel);
            if (idx >= 0) {
                tabs.setToolTipTextAt(idx, panel.filePath() == null ? panel.displayTitle() : panel.filePath().toString());
            }
        });
        headers.put(panel, header);
        int idx = tabs.getTabCount();
        tabs.addTab(display, DbIcons.of(DbIcons.Kind.QUERY, 14), panel);
        tabs.setTabComponentAt(idx, header);
        tabs.setToolTipTextAt(idx, file == null ? display : file.toString());
        tabs.setSelectedComponent(panel);
        SwingUtilities.invokeLater(panel::focusEditor);
        return panel;
    }

    private void chooseOpenFile() {
        JFileChooser chooser = new JFileChooser(config.lastDirectory());
        chooser.setFileFilter(new FileNameExtensionFilter("SQL files (*.sql)", "sql"));
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            config.lastDirectory(chooser.getSelectedFile().getParent());
            openFile(chooser.getSelectedFile().toPath());
        }
    }

    public void openFile(Path path) {
        try {
            String text = Files.readString(path, StandardCharsets.UTF_8);
            String name = path.getFileName() == null ? "Query" : path.getFileName().toString();
            addEditor(name, text, path, null);
            config.addRecentFile(path.toAbsolutePath().toString());
        } catch (IOException e) {
            showError("Open failed", "Cannot read " + path, e);
        }
    }

    private void saveActiveEditor() {
        withEditor(SqlEditorPanel::save);
    }

    private void saveActiveEditorAs() {
        withEditor(SqlEditorPanel::saveAs);
    }

    public void openConnectionDialog(DbConnectionInfo existing) {
        boolean wasOpen = existing != null && sessions.isOpen(existing.id());
        ConnectionDialog dialog = new ConnectionDialog(this, kernel, existing);
        ConnectionDialog.Result result = dialog.openDialog();
        if (result == null) {
            return;
        }
        config.saveConnection(result.info());
        config.setConnectionGroup(result.info().id(), dialog.group());
        if (wasOpen) {
            sessions.close(existing.id());
        }
        refreshConnections();
        if (result.connectNow() || wasOpen) {
            connectAsync(result.info().id());
        } else {
            status("Saved connection '" + result.info().name() + "'");
        }
    }

    public void connectAsync(String connectionId) {
        DbConnectionInfo info = config.connection(connectionId);
        if (info == null) {
            status("Connection not found: " + connectionId);
            return;
        }
        if (sessions.isOpen(connectionId)) {
            refreshConnections();
            status("Connected to " + info.name() + " (" + info.routeLabel() + ")");
            return;
        }
        status("Connecting to " + info.name() + "…");
        new SwingWorker<JdbcSession, Void>() {
            @Override
            protected JdbcSession doInBackground() {
                return sessions.open(info);
            }

            @Override
            protected void done() {
                try {
                    get();
                    config.lastConnectionId(info.id());
                    activeConnectionId = info.id();
                    refreshConnections();
                    status("Connected to " + info.name() + " (" + info.routeLabel() + ")");
                } catch (Exception e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    status("Connection failed: " + info.name());
                    DbUi.showError(DbMainFrame.this, "Connection failed",
                            cause.getMessage() == null ? cause.toString() : cause.getMessage());
                }
            }
        }.execute();
    }

    public void disconnectConnection(String connectionId) {
        JdbcSession session = sessions.get(connectionId);
        if (session != null && !session.isClosed() && !session.autoCommit()) {
            if (!DbUi.confirm(this, "Disconnect", "This connection has an uncommitted transaction.\n"
                    + "Disconnecting will roll it back. Continue?")) {
                return;
            }
        }
        sessions.close(connectionId);
        refreshConnections();
        status("Disconnected");
    }

    public void duplicateConnection(DbConnectionInfo info) {
        if (info == null) {
            return;
        }
        DbConnectionInfo copy = new DbConnectionInfo(DbConnectionInfo.newId(), info.name() + " copy",
                info.driverId(), info.url(), info.user(), info.password(), info.autoCommit(), info.readOnly(),
                info.colorTag(), info.loginTimeoutSeconds(), info.isolation(), info.extraProperties(),
                info.sshHost(), info.sshPort(), info.sshUser(), info.sshPassword(), info.sshLocalPort(),
                info.sshKeyPath(), info.sshKeyPassphrase());
        config.saveConnection(copy);
        String group = config.connectionGroup(info.id());
        if (!group.isBlank()) {
            config.setConnectionGroup(copy.id(), group);
        }
        refreshConnections();
        status("Duplicated connection '" + info.name() + "'");
    }

    public void deleteConnection(DbConnectionInfo info) {
        if (info == null) {
            return;
        }
        if (!DbUi.confirm(this, "Delete connection", "Delete saved connection '" + info.name() + "'?")) {
            return;
        }
        sessions.close(info.id());
        config.deleteConnection(info.id());
        if (info.id().equals(activeConnectionId)) {
            activeConnectionId = null;
        }
        refreshConnections();
        status("Deleted connection '" + info.name() + "'");
    }

    @Override
    public void runTablePreview(JdbcSession session, TableInfo table) {
        if (session == null || table == null) {
            return;
        }
        DbDriverProvider provider = kernel.driverManager().provider(session.info().driverId());
        String sql = provider != null
                ? provider.previewSql(table.schema(), table.name(), 100)
                : "SELECT * FROM " + table.qualifiedName();
        SqlEditorPanel panel = addEditor(null, sql, null, session.info());
        if (panel != null) {
            SwingUtilities.invokeLater(panel::run);
        }
    }

    @Override
    public void openResult(String title, JdbcSession session, QueryResultSet result) {
        if (result == null) {
            return;
        }
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(() -> openResult(title, session, result));
            return;
        }
        String display = title == null || title.isBlank() ? "Result" : title;
        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.setBackground(DbTheme.canvas());
        net.thevpc.dbclient.desktop.ui.ResultTablePanel grid =
                new net.thevpc.dbclient.desktop.ui.ResultTablePanel(this, session, result);
        wrapper.add(grid, BorderLayout.CENTER);
        Runnable close = () -> {
            int idx = tabs.indexOfComponent(wrapper);
            if (idx >= 0) {
                tabs.removeTabAt(idx);
            }
        };
        TabHeader header = new TabHeader(display, DbIcons.Kind.TABLE, close);
        int idx = tabs.getTabCount();
        tabs.addTab(display, DbIcons.of(DbIcons.Kind.TABLE, 14), wrapper);
        tabs.setTabComponentAt(idx, header);
        tabs.setToolTipTextAt(idx, display);
        tabs.setSelectedComponent(wrapper);
    }

    @Override
    public JdbcSession ensureConnected(String connectionId) {
        DbConnectionInfo info = config.connection(connectionId);
        if (info == null) {
            throw new DbClientException("Unknown connection: " + connectionId);
        }
        return sessions.open(info);
    }

    @Override
    public JdbcSession connectedSession(String connectionId) {
        return connectionId == null ? null : sessions.get(connectionId);
    }

    @Override
    public void exportResult(QueryResultSet result) {
        if (result == null) {
            showInfo("Export result", "Run a query and select a result first.");
            return;
        }
        List<DbResultExporter> exporters = kernel.registry().extensions(DbResultExporter.class);
        if (exporters.isEmpty()) {
            showInfo("Export result", "No result exporter plugin is available.");
            return;
        }
        ExportOptionsDialog optionsDialog = new ExportOptionsDialog(this, result, exporters);
        ExportOptionsDialog.Spec spec = optionsDialog.open();
        if (spec == null) {
            return;
        }
        DbResultExporter exporter = spec.exporter();
        final QueryResultSet exportResult = result.withColumns(spec.columns());
        JFileChooser chooser = new JFileChooser(config.lastDirectory());
        chooser.setFileFilter(new FileNameExtensionFilter(exporter.label(), exporter.fileExtension()));
        chooser.setSelectedFile(new java.io.File("result-" + LocalDateTime.now().format(FILE_TS) + "." + exporter.fileExtension()));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        Path target = chooser.getSelectedFile().toPath();
        if (!target.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith("." + exporter.fileExtension().toLowerCase(java.util.Locale.ROOT))) {
            target = target.resolveSibling(target.getFileName() + "." + exporter.fileExtension());
        }
        config.lastDirectory(target.toAbsolutePath().getParent().toString());
        final Path finalTarget = target;
        status("Exporting " + exportResult.rowCount() + " row(s)…");
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws Exception {
                exporter.export(exportResult, finalTarget, spec.options());
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    status("Exported " + exportResult.rowCount() + " row(s) to " + finalTarget);
                } catch (Exception e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    showError("Export failed", cause.getMessage(), cause);
                }
            }
        }.execute();
    }

    private void exportActiveResult() {
        SqlEditorPanel editor = activeEditor();
        if (editor == null || editor.currentResult() == null) {
            showInfo("Export result", "Run a query first, then export the result grid.");
            return;
        }
        exportResult(editor.currentResult());
    }

    private DbActionContext activeActionContext() {
        SqlEditorPanel editor = activeEditor();
        String connId = editor != null && editor.selectedConnectionId() != null
                ? editor.selectedConnectionId() : activeConnectionId;
        JdbcSession session = connId == null ? null : sessions.get(connId);
        QueryResultSet result = editor == null ? null : editor.currentResult();
        return new DbActionContext(this, session, result, null);
    }

    private void openSettings() {
        SettingsDialog dialog = new SettingsDialog(this, config, () -> {
            DbTheme.apply(config.theme(), config.uiScale(), this);
            refreshConnectorsForSettings();
        });
        dialog.setVisible(true);
    }

    private void refreshConnectorsForSettings() {
        kernel.driverManager().setPooling(config.connectionPooling(), config.connectionPoolSize());
        for (SqlEditorPanel p : headers.keySet()) {
            p.refreshConnections();
            p.applyResultLayout();
            p.setLineWrap(config.editorLineWrap());
        }
        onThemeChanged();
    }

    private void applyThemePreference(String theme) {
        config.theme(theme);
        DbTheme.apply(theme, config.uiScale(), this);
        updateThemeSelection();
    }

    private void toggleTheme() {
        String current = DbTheme.isDark() ? "dark" : "light";
        applyThemePreference(current.equals("dark") ? "light" : "dark");
    }

    private void updateThemeSelection() {
        String pref = config.theme();
        String[] values = {"system", "light", "dark", "contrast"};
        for (int i = 0; i < themeItems.size() && i < values.length; i++) {
            themeItems.get(i).setSelected(values[i].equals(pref));
        }
        if (themeButton != null) {
            themeButton.setIcon(DbIcons.of(DbTheme.isDark() ? DbIcons.Kind.SUN : DbIcons.Kind.MOON, 16));
        }
    }

    private void onThemeChanged() {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(this::onThemeChanged);
            return;
        }
        getContentPane().setBackground(DbTheme.canvas());
        JMenuBar mb = getJMenuBar();
        if (mb != null) {
            mb.setBackground(DbTheme.canvas());
        }
        statusLabel.setForeground(DbTheme.textMuted());
        statusRight.setForeground(DbTheme.textMuted());
        updateThemeSelection();
        DbI18n.applyOrientation(getRootPane());
        revalidate();
        repaint();
    }

    private void changeFontSize(int delta) {
        config.editorFontSize(config.editorFontSize() + delta);
        DbTheme.apply(config.theme(), config.uiScale(), this);
        status("Editor font size: " + config.editorFontSize());
    }

    private void setSidebarVisible(boolean visible) {
        if (visible) {
            sidebar.setVisible(true);
            split.setDividerLocation(config.sidebarWidth());
        } else {
            if (split.getDividerLocation() > 120) {
                config.sidebarWidth(split.getDividerLocation());
            }
            sidebar.setVisible(false);
            split.setDividerLocation(0);
        }
        config.sidebarVisible(visible);
        if (sidebarItem != null) {
            sidebarItem.setSelected(visible);
        }
        split.revalidate();
        split.repaint();
    }

    private void showHistory() {
        new HistoryDialog(this, kernel, (entry, connection) -> {
            if (connection != null) {
                openSqlEditorForConnection(connection, entry.sql());
            } else {
                openSqlEditor(null, entry.sql(), (DbConnectionInfo) null);
            }
        }).setVisible(true);
    }

    private void showDumpRestore() {
        DbConnectionInfo c = selectedOrActiveConnection();
        if (c == null) {
            showInfo("Dump / Restore", "Select a connection first.");
            return;
        }
        JdbcSession session = sessions.get(c.id());
        if (session == null) {
            showInfo("Dump / Restore", "Connect to '" + c.name() + "' first.");
            return;
        }
        new DumpRestoreDialog(this, session).setVisible(true);
    }

    private void showCreateTable() {
        DbConnectionInfo c = selectedOrActiveConnection();
        new CreateTableDialog(this, this, c == null ? null : c.id()).setVisible(true);
    }

    private void exportConnections() {
        List<DbConnectionInfo> connections = config.connections();
        if (connections.isEmpty()) {
            showInfo(DbI18n.tr("Export Connections"), DbI18n.tr("No saved connections to export"));
            return;
        }
        JFileChooser chooser = new JFileChooser(config.lastDirectory());
        chooser.setFileFilter(new FileNameExtensionFilter("Connection profiles (*.json, *.tson)", "json", "tson"));
        chooser.setSelectedFile(new java.io.File("dbclient-connections.json"));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        Path target = chooser.getSelectedFile().toPath();
        if (!target.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".json")
                && !target.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".tson")) {
            target = target.resolveSibling(target.getFileName() + ".json");
        }
        int answer = JOptionPane.showConfirmDialog(this,
                DbI18n.tr("Include database and SSH passwords in the exported file?"),
                DbI18n.tr("Export Connections"),
                JOptionPane.YES_NO_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
        if (answer == JOptionPane.CANCEL_OPTION || answer == JOptionPane.CLOSED_OPTION) {
            return;
        }
        boolean includePasswords = answer == JOptionPane.YES_OPTION;
        final Path finalTarget = target;
        try {
            net.thevpc.dbclient.core.config.ConnectionProfileService.exportConnections(connections, finalTarget, includePasswords);
            config.lastDirectory(finalTarget.toAbsolutePath().getParent().toString());
            status(DbI18n.tr("Exported %d connection(s) to %s", connections.size(), finalTarget));
        } catch (Exception e) {
            showError(DbI18n.tr("Export connections failed"),
                    e.getMessage() == null ? e.toString() : e.getMessage(), e);
        }
    }

    private void importConnections() {
        JFileChooser chooser = new JFileChooser(config.lastDirectory());
        chooser.setFileFilter(new FileNameExtensionFilter("Connection profiles (*.json, *.tson)", "json", "tson"));
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        Path source = chooser.getSelectedFile().toPath();
        try {
            List<DbConnectionInfo> imported = net.thevpc.dbclient.core.config.ConnectionProfileService.importConnections(source);
            int count = net.thevpc.dbclient.core.config.ConnectionProfileService.importIntoConfig(config, imported);
            config.lastDirectory(source.toAbsolutePath().getParent().toString());
            refreshConnections();
            status(DbI18n.tr("Imported %d connection(s)", count));
        } catch (Exception e) {
            showError(DbI18n.tr("Import connections failed"),
                    e.getMessage() == null ? e.toString() : e.getMessage(), e);
        }
    }

    private void showDataSearch() {
        DbConnectionInfo c = selectedOrActiveConnection();
        new DataSearchDialog(this, this, kernel, c == null ? null : c.id()).setVisible(true);
    }

    private void showSchemaSearch() {
        DbConnectionInfo c = selectedOrActiveConnection();
        new SchemaSearchDialog(this, this, kernel, c == null ? null : c.id()).setVisible(true);
    }

    private void showImportData() {
        DbConnectionInfo c = selectedOrActiveConnection();
        new ImportDataDialog(this, this, kernel, c == null ? null : c.id()).setVisible(true);
    }

    private void onPluginsReloaded() {
        themeItems.clear();
        sidebarItem = null;
        setJMenuBar(buildMenuBar());
        onThemeChanged();
        refreshConnections();
        status("Plugins reloaded (" + kernel.pluginCount() + " loaded)");
    }

    private void showShortcuts() {
        showInfo("Keyboard shortcuts", """
                Ctrl+N          New connection
                Ctrl+T          New SQL editor
                Ctrl+O          Open SQL file
                Ctrl+S          Save SQL file
                Ctrl+Shift+S    Save SQL file as
                F5              Run SQL
                Shift+F5        Run selected SQL
                Ctrl+E          Explain plan
                Ctrl+/          Toggle comment
                Ctrl+D          Duplicate line / selection
                Ctrl+L          Select line
                Ctrl+F          Find
                Ctrl+H          Replace
                F3 / Shift+F3   Find next / previous
                Ctrl+Space      SQL completion
                Shift+Ctrl+F    Format SQL
                Ctrl+B          Toggle sidebar
                Ctrl+Shift+H    Query history
                Alt+Ctrl+F      Search data across tables
                Ctrl++ / Ctrl+- Editor font size
                Ctrl+,          Settings""");
    }

    private void showAbout() {
        long open = sessions.all().size();
        showInfo("About dbclient", DbClientInfo.NAME + " " + DbClientInfo.VERSION + "\n"
                + DbClientInfo.DESCRIPTION + "\n\n"
                + "Java " + System.getProperty("java.version") + "\n"
                + kernel.pluginCount() + " plugin(s) loaded · " + kernel.pluginCoordinates().size() + " external coordinate(s)\n"
                + open + " open session(s) · " + config.connections().size() + " saved connection(s)\n\n"
                + "Plugins are resolved by Nuts via NClassLoader + NServiceLoader from Maven coordinates.\n"
                + "Config folder: " + DbPaths.home());
    }

    private void restoreWindowState(String state) {
        boolean restored = false;
        if (state != null && !state.isBlank()) {
            String[] parts = state.split(",");
            if (parts.length >= 5) {
                try {
                    int x = Integer.parseInt(parts[0].trim());
                    int y = Integer.parseInt(parts[1].trim());
                    int w = Math.max(980, Integer.parseInt(parts[2].trim()));
                    int h = Math.max(620, Integer.parseInt(parts[3].trim()));
                    boolean max = Boolean.parseBoolean(parts[4].trim());
                    setBounds(x, y, w, h);
                    if (max) {
                        setExtendedState(MAXIMIZED_BOTH);
                    }
                    restored = true;
                } catch (RuntimeException ignored) {
                }
            }
        }
        if (!restored) {
            setSize(1360, 860);
            setLocationRelativeTo(null);
        }
    }

    private String encodeWindowState() {
        int state = getExtendedState();
        boolean max = (state & MAXIMIZED_BOTH) == MAXIMIZED_BOTH;
        if (max) {
            java.awt.Rectangle b = getBounds();
            return b.x + "," + b.y + "," + b.width + "," + b.height + ",true";
        }
        java.awt.Rectangle b = getBounds();
        return b.x + "," + b.y + "," + b.width + "," + b.height + ",false";
    }

    private void closeApplication() {
        for (SqlEditorPanel p : new ArrayList<>(headers.keySet())) {
            if (!p.confirmClose()) {
                return;
            }
        }
        boolean last = OPEN_WINDOWS.size() <= 1;
        if (last) {
            List<DbConfig.OpenTab> openTabs = new ArrayList<>();
            for (int i = 0; i < tabs.getTabCount(); i++) {
                Component content = tabs.getComponentAt(i);
                if (content instanceof SqlEditorPanel p) {
                    openTabs.add(new DbConfig.OpenTab(p.editorTitle(), p.editorText(),
                            p.filePath() == null ? "" : p.filePath().toString(),
                            p.selectedConnectionId() == null ? "" : p.selectedConnectionId()));
                }
            }
            config.saveOpenTabs(openTabs);
            config.saveOpenConnectionIds(sessions.ids());
            config.windowState(encodeWindowState());
            if (sidebar.isVisible() && split.getDividerLocation() > 120) {
                config.sidebarWidth(split.getDividerLocation());
            }
        }
        OPEN_WINDOWS.remove(this);
        DbTheme.removeChangeListener(themeListener);
        for (SqlEditorPanel p : new ArrayList<>(headers.keySet())) {
            p.dispose();
        }
        sidebar.dispose();
        sessions.closeAll();
        dispose();
        if (last) {
            kernel.close();
            System.exit(0);
        }
    }

    private static BufferedImage buildIcon() {
        int size = 64;
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(new Color(0x02, 0x84, 0xC7));
            g2.fillRoundRect(2, 2, size - 4, size - 4, 16, 16);
            DbIcons.paint(g2, DbIcons.Kind.DATABASE, 14, 14, 36, Color.WHITE);
        } finally {
            g2.dispose();
        }
        return img;
    }

    private final class TabHeader extends JPanel {
        private final JLabel titleLabel;
        private final SqlEditorPanel editor;

        TabHeader(String title, DbIcons.Kind icon, SqlEditorPanel editor) {
            this(title, icon, editor == null ? null : (Runnable) () -> closeEditor(editor), editor);
        }

        TabHeader(String title, DbIcons.Kind icon, Runnable closeAction) {
            this(title, icon, closeAction, null);
        }

        private TabHeader(String title, DbIcons.Kind icon, Runnable closeAction, SqlEditorPanel editor) {
            super(new FlowLayout(FlowLayout.LEFT, 6, 2));
            this.editor = editor;
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(0, 4, 0, 2));
            JLabel iconLabel = new JLabel(DbIcons.of(icon, 14, closeAction == null ? DbTheme.textMuted() : DbTheme.accent()));
            titleLabel = new JLabel(title);
            titleLabel.setFont(DbFonts.ui(closeAction == null ? Font.BOLD : Font.PLAIN, 12.5f));
            titleLabel.setForeground(DbTheme.text());
            add(iconLabel);
            add(titleLabel);
            if (closeAction != null) {
                JButton close = new JButton(DbIcons.of(DbIcons.Kind.CLOSE, 12, DbTheme.textMuted()));
                close.setContentAreaFilled(false);
                close.setBorderPainted(false);
                close.setFocusable(false);
                close.setMargin(new java.awt.Insets(2, 3, 2, 3));
                close.setToolTipText("Close tab (Ctrl+W)");
                close.addActionListener(e -> closeAction.run());
                add(close);
            }
        }

        void updateTitle() {
            if (editor != null) {
                titleLabel.setText(editor.displayTitle());
            }
        }
    }

    private void closeActiveEditor() {
        SqlEditorPanel editor = activeEditor();
        if (editor != null) {
            closeEditor(editor);
        }
    }

    private void closeEditor(SqlEditorPanel editor) {
        int idx = tabs.indexOfComponent(editor);
        if (idx < 0) {
            return;
        }
        if (!editor.confirmClose()) {
            return;
        }
        tabs.remove(idx);
        headers.remove(editor);
        editor.dispose();
    }
}
