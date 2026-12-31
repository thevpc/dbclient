package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.model.DbConnectionInfo;
import net.thevpc.dbclient.core.model.DbQueryHistoryEntry;
import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.core.session.QueryBatch;
import net.thevpc.dbclient.core.session.QueryResultSet;
import net.thevpc.dbclient.core.session.TableColumn;
import net.thevpc.dbclient.core.session.TableInfo;
import net.thevpc.dbclient.core.sql.SqlFormatter;
import net.thevpc.dbclient.core.sql.SqlScriptSplitter;
import net.thevpc.dbclient.desktop.api.DbShell;
import org.fife.ui.autocomplete.AutoCompletion;
import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;
import org.fife.ui.rsyntaxtextarea.SyntaxConstants;
import org.fife.ui.rsyntaxtextarea.Theme;
import org.fife.ui.rtextarea.RTextScrollPane;
import org.fife.ui.rtextarea.SearchContext;
import org.fife.ui.rtextarea.SearchEngine;
import org.fife.ui.rtextarea.SearchResult;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** SQL editor tab with toolbar, completion, find/replace, explain plan and results pane. */
public final class SqlEditorPanel extends JPanel {
    private final DbShell shell;
    private final RSyntaxTextArea editor;
    private final RTextScrollPane editorScroll;
    private final JPanel editorWrapper = new JPanel(new BorderLayout());
    private final JPanel findBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 4));
    private final JTextField findField = new JTextField(18);
    private final JTextField replaceField = new JTextField(18);
    private final JCheckBox matchCaseCheck = new JCheckBox("Match case");
    private final JLabel replaceLabel = DbUi.mutedLabel("Replace");
    private final SqlCompletionProvider completionProvider = new SqlCompletionProvider();
    private final AutoCompletion autoCompletion;
    private final JComboBox<DbConnectionInfo> connectionCombo = new JComboBox<>();
    private final JTabbedPane resultsTabs = new JTabbedPane();
    private final JTextArea messagesArea = new JTextArea();
    private final JLabel stateLabel = new JLabel("Ready");
    private final JButton runButton;
    private final JButton stopButton;
    private final Runnable themeListener = this::applyTheme;
    private String title;
    private Path filePath;
    private boolean dirty;
    private boolean loading;
    private Runnable onStateChanged;
    private SwingWorker<QueryBatch, Void> worker;
    private volatile JdbcSession runningSession;
    private volatile QueryResultSet currentResult;
    private long runSeq;
    private String lastSql;
    private DbConnectionInfo lastInfo;
    private int currentFetchLimit;

    public SqlEditorPanel(DbShell shell, String title, String initialSql, Path filePath, String connectionId) {
        this.shell = shell;
        this.title = title == null || title.isBlank() ? "Query" : title;
        this.filePath = filePath;
        setLayout(new BorderLayout());
        setBackground(DbTheme.canvas());

        editor = new RSyntaxTextArea(20, 90);
        editor.setSyntaxEditingStyle(SyntaxConstants.SYNTAX_STYLE_SQL);
        editor.setCodeFoldingEnabled(true);
        editor.setBracketMatchingEnabled(true);
        editor.setMarkOccurrences(true);
        editor.setAutoIndentEnabled(true);
        editor.setTabsEmulated(true);
        editor.setAntiAliasingEnabled(true);
        editor.setTabSize(shell.config().editorTabSize());
        editor.setLineWrap(shell.config().editorLineWrap());
        editor.setWrapStyleWord(shell.config().editorLineWrap());
        editor.setText(initialSql == null ? "" : initialSql);
        editorScroll = new RTextScrollPane(editor);
        editorScroll.setLineNumbersEnabled(true);
        editorScroll.setFoldIndicatorEnabled(true);
        editorScroll.setBorder(BorderFactory.createEmptyBorder());
        editor.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                markDirty();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                markDirty();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                markDirty();
            }
        });
        installEditorKeys();
        buildFindBar();
        editorWrapper.setOpaque(false);
        editorWrapper.add(findBar, BorderLayout.NORTH);
        editorWrapper.add(editorScroll, BorderLayout.CENTER);
        findBar.setVisible(false);

        autoCompletion = new AutoCompletion(completionProvider);
        autoCompletion.setAutoActivationEnabled(true);
        autoCompletion.setAutoActivationDelay(350);
        autoCompletion.setAutoCompleteSingleChoices(false);
        autoCompletion.setShowDescWindow(false);
        autoCompletion.setChoicesWindowSize(340, 180);
        autoCompletion.setTriggerKey(KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, java.awt.event.InputEvent.CTRL_DOWN_MASK));
        autoCompletion.install(editor);

        runButton = DbUi.accent(DbUi.button("Run", DbIcons.Kind.PLAY, "Execute SQL (F5 / Ctrl+Enter)", this::run));
        JButton runSelection = DbUi.button("Selection", DbIcons.Kind.QUERY, "Execute selected SQL only", this::runSelection);
        stopButton = DbUi.button(null, DbIcons.Kind.STOP, "Cancel running query", this::stop);
        stopButton.setText("");
        stopButton.setEnabled(false);
        JButton explainButton = DbUi.iconButton(DbIcons.Kind.INFO, "Explain plan (Ctrl+E)", this::explain);
        JButton formatButton = DbUi.iconButton(DbIcons.Kind.FORMAT, "Format SQL (Shift+Ctrl+F)", this::formatSql);
        JButton commitButton = DbUi.iconButton(DbIcons.Kind.COMMIT, "Commit transaction", this::commit);
        JButton rollbackButton = DbUi.iconButton(DbIcons.Kind.ROLLBACK, "Rollback transaction", this::rollback);

        JPanel toolbar = new JPanel(new BorderLayout(8, 0));
        toolbar.setBackground(DbTheme.surface());
        toolbar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, DbTheme.border()),
                new EmptyBorder(6, 8, 6, 8)));
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        left.setOpaque(false);
        left.add(runButton);
        left.add(runSelection);
        left.add(stopButton);
        left.add(Box.createHorizontalStrut(4));
        left.add(explainButton);
        left.add(formatButton);
        left.add(commitButton);
        left.add(rollbackButton);
        toolbar.add(left, BorderLayout.WEST);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        right.setOpaque(false);
        right.add(DbUi.mutedLabel("Connection"));
        connectionCombo.setPreferredSize(new Dimension(210, 28));
        connectionCombo.setMaximumRowCount(16);
        connectionCombo.addActionListener(e -> {
            DbConnectionInfo c = (DbConnectionInfo) connectionCombo.getSelectedItem();
            if (c != null) {
                shell.config().lastConnectionId(c.id());
                refreshCompletionSchema();
            }
        });
        right.add(connectionCombo);
        toolbar.add(right, BorderLayout.EAST);
        add(toolbar, BorderLayout.NORTH);

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, editorWrapper, buildResultsPane());
        split.setResizeWeight(0.46);
        split.setBorder(BorderFactory.createEmptyBorder());
        split.setDividerSize(6);
        split.setContinuousLayout(true);
        add(split, BorderLayout.CENTER);

        JPanel statusBar = new JPanel(new BorderLayout());
        statusBar.setBackground(DbTheme.surface());
        statusBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, DbTheme.border()),
                new EmptyBorder(3, 8, 3, 8)));
        stateLabel.setFont(DbFonts.ui(Font.PLAIN, 11.5f));
        stateLabel.setForeground(DbTheme.textMuted());
        statusBar.add(stateLabel, BorderLayout.WEST);
        add(statusBar, BorderLayout.SOUTH);

        refreshConnections();
        if (connectionId != null && !connectionId.isBlank()) {
            selectConnection(connectionId);
        } else {
            selectConnection(shell.config().lastConnectionId());
        }
        applyTheme();
        DbTheme.addChangeListener(themeListener);
        loading = false;
        dirty = false;
        SwingUtilities.invokeLater(this::refreshCompletionSchema);
    }

    private void buildFindBar() {
        findBar.setBackground(DbTheme.surfaceRaised());
        findBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, DbTheme.border()),
                new EmptyBorder(4, 8, 4, 8)));
        DbUi.styleField(findField, "Find…");
        DbUi.styleField(replaceField, "Replace with…");
        findField.setPreferredSize(new Dimension(180, 26));
        replaceField.setPreferredSize(new Dimension(180, 26));
        matchCaseCheck.setOpaque(false);
        matchCaseCheck.setFont(DbFonts.ui(Font.PLAIN, 11.5f));
        replaceLabel.setFont(DbFonts.ui(Font.PLAIN, 11.5f));
        findBar.add(DbUi.label("Find"));
        findBar.add(findField);
        findBar.add(replaceLabel);
        findBar.add(replaceField);
        findBar.add(matchCaseCheck);
        findBar.add(DbUi.smallButton("Previous", null, "Find previous (Shift+Enter)", () -> find(false)));
        findBar.add(DbUi.smallButton("Next", null, "Find next (Enter)", () -> find(true)));
        findBar.add(DbUi.smallButton("Replace", DbIcons.Kind.EDIT, "Replace current match", this::replaceOne));
        findBar.add(DbUi.smallButton("All", null, "Replace all", this::replaceAll));
        findBar.add(DbUi.smallIconButton(DbIcons.Kind.CLOSE, "Close find (Esc)", this::hideFindBar));
        findField.addActionListener(e -> find(true));
        replaceField.addActionListener(e -> replaceOne());
        findField.addKeyListener(new java.awt.event.KeyAdapter() {
            @Override
            public void keyPressed(java.awt.event.KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ESCAPE) {
                    hideFindBar();
                } else if (e.getKeyCode() == KeyEvent.VK_ENTER && e.isShiftDown()) {
                    find(false);
                    e.consume();
                }
            }
        });
    }

    public void showFindBar(boolean replace) {
        replaceField.setVisible(replace);
        replaceLabel.setVisible(replace);
        findBar.setVisible(true);
        findBar.revalidate();
        findBar.repaint();
        String selected = editor.getSelectedText();
        if (selected != null && !selected.isBlank() && !selected.contains("\n")) {
            findField.setText(selected);
        }
        findField.requestFocusInWindow();
        findField.selectAll();
    }

    public void hideFindBar() {
        findBar.setVisible(false);
        editor.requestFocusInWindow();
    }

    private SearchContext currentSearchContext() {
        SearchContext ctx = new SearchContext();
        ctx.setSearchFor(findField.getText());
        ctx.setMatchCase(matchCaseCheck.isSelected());
        ctx.setSearchForward(true);
        ctx.setSearchWrap(true);
        ctx.setRegularExpression(false);
        ctx.setSearchSelectionOnly(false);
        return ctx;
    }

    public void findNext() {
        find(true);
    }

    public void findPrevious() {
        find(false);
    }

    private void find(boolean forward) {
        if (!findBar.isVisible()) {
            showFindBar(false);
            return;
        }
        if (findField.getText().isEmpty()) {
            return;
        }
        SearchContext ctx = currentSearchContext();
        ctx.setSearchForward(forward);
        SearchResult res = SearchEngine.find(editor, ctx);
        setState(res.wasFound() ? "Match found" + (res.isWrapped() ? " (wrapped)" : "") : "No more matches", false);
    }

    private void replaceOne() {
        if (findField.getText().isEmpty()) {
            return;
        }
        SearchContext ctx = currentSearchContext();
        ctx.setReplaceWith(replaceField.getText());
        SearchResult res = SearchEngine.replace(editor, ctx);
        setState(res.wasFound() ? "Replaced" : "No match to replace", false);
    }

    private void replaceAll() {
        if (findField.getText().isEmpty()) {
            return;
        }
        SearchContext ctx = currentSearchContext();
        ctx.setReplaceWith(replaceField.getText());
        SearchResult res = SearchEngine.replaceAll(editor, ctx);
        setState("Replaced " + res.getCount() + " occurrence(s)", false);
        shell.status("Replaced " + res.getCount() + " occurrence(s)");
    }

    private JComponent buildResultsPane() {
        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.setBackground(DbTheme.surface());
        resultsTabs.setBorder(BorderFactory.createEmptyBorder());
        messagesArea.setEditable(false);
        messagesArea.setLineWrap(false);
        messagesArea.setText("Run a query with F5 or Ctrl+Enter. Results will appear here.\n");
        DbUi.styleArea(messagesArea, true);
        JScrollPane msgScroll = new JScrollPane(messagesArea);
        msgScroll.setBorder(BorderFactory.createEmptyBorder());
        resultsTabs.addTab("Messages", msgScroll);
        wrapper.add(resultsTabs, BorderLayout.CENTER);
        return wrapper;
    }

    private void installEditorKeys() {
        editor.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0), "dbclient.run");
        editor.getActionMap().put("dbclient.run", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                run();
            }
        });
        editor.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, java.awt.event.InputEvent.CTRL_DOWN_MASK), "dbclient.run");
        editor.getActionMap().put("dbclient.run", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                run();
            }
        });
        editor.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_F5, java.awt.event.InputEvent.SHIFT_DOWN_MASK), "dbclient.format");
        editor.getActionMap().put("dbclient.format", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                formatSql();
            }
        });
        editor.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_E, java.awt.event.InputEvent.CTRL_DOWN_MASK), "dbclient.explain");
        editor.getActionMap().put("dbclient.explain", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                explain();
            }
        });
        editor.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_F, java.awt.event.InputEvent.CTRL_DOWN_MASK), "dbclient.find");
        editor.getActionMap().put("dbclient.find", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                showFindBar(false);
            }
        });
        editor.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_H, java.awt.event.InputEvent.CTRL_DOWN_MASK), "dbclient.replace");
        editor.getActionMap().put("dbclient.replace", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                showFindBar(true);
            }
        });
        editor.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "dbclient.escape");
        editor.getActionMap().put("dbclient.escape", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (findBar.isVisible()) {
                    hideFindBar();
                }
            }
        });
    }

    public void setOnStateChanged(Runnable callback) {
        this.onStateChanged = callback;
    }

    private void markDirty() {
        if (loading) {
            return;
        }
        if (!dirty) {
            dirty = true;
            fireStateChanged();
        }
    }

    private void fireStateChanged() {
        if (onStateChanged != null) {
            onStateChanged.run();
        }
    }

    public String displayTitle() {
        return title + (dirty ? " •" : "");
    }

    public String editorTitle() {
        return title;
    }

    public boolean isDirty() {
        return dirty;
    }

    public Path filePath() {
        return filePath;
    }

    public String editorText() {
        return editor.getText();
    }

    public void setEditorText(String text) {
        loading = true;
        editor.setText(text == null ? "" : text);
        editor.setCaretPosition(0);
        loading = false;
        dirty = false;
        fireStateChanged();
    }

    public void setTitle(String title) {
        this.title = title == null || title.isBlank() ? "Query" : title;
        fireStateChanged();
    }

    public void setFilePath(Path path) {
        this.filePath = path;
        if (path != null && path.getFileName() != null) {
            this.title = path.getFileName().toString();
        }
        fireStateChanged();
    }

    public void selectConnection(String connectionId) {
        if (connectionId == null) {
            return;
        }
        for (int i = 0; i < connectionCombo.getItemCount(); i++) {
            DbConnectionInfo c = connectionCombo.getItemAt(i);
            if (c.id().equals(connectionId)) {
                connectionCombo.setSelectedIndex(i);
                return;
            }
        }
    }

    public void refreshConnections() {
        String selectedId = null;
        if (connectionCombo.getSelectedItem() instanceof DbConnectionInfo c) {
            selectedId = c.id();
        }
        connectionCombo.removeAllItems();
        List<DbConnectionInfo> connections = shell.config().connections();
        for (DbConnectionInfo c : connections) {
            connectionCombo.addItem(c);
        }
        if (selectedId != null) {
            selectConnection(selectedId);
        }
        if (connectionCombo.getSelectedItem() == null && !connections.isEmpty()) {
            selectConnection(shell.config().lastConnectionId());
        }
        if (connectionCombo.getSelectedItem() == null && !connections.isEmpty()) {
            connectionCombo.setSelectedIndex(0);
        }
    }

    private DbConnectionInfo selectedConnection() {
        return (DbConnectionInfo) connectionCombo.getSelectedItem();
    }

    private void refreshCompletionSchema() {
        String id = selectedConnectionId();
        if (id == null) {
            completionProvider.clearSchemaItems();
            return;
        }
        JdbcSession session = shell.connectedSession(id);
        if (session == null) {
            return;
        }
        new SwingWorker<SchemaSnapshot, Void>() {
            @Override
            protected SchemaSnapshot doInBackground() {
                Set<String> tables = new LinkedHashSet<>();
                Set<String> columns = new LinkedHashSet<>();
                try {
                    List<TableInfo> list = session.tables();
                    int tableCount = 0;
                    for (TableInfo t : list) {
                        if (tableCount++ >= 120) {
                            break;
                        }
                        tables.add(t.name());
                        if (t.schema() != null && !t.schema().isBlank()) {
                            tables.add(t.schema() + "." + t.name());
                        }
                        if (columns.size() < 800) {
                            try {
                                for (TableColumn c : session.columns(t.catalog(), t.schema(), t.name())) {
                                    columns.add(c.name());
                                    if (columns.size() >= 800) {
                                        break;
                                    }
                                }
                            } catch (RuntimeException ignored) {
                            }
                        }
                    }
                } catch (RuntimeException ignored) {
                }
                return new SchemaSnapshot(tables, columns);
            }

            @Override
            protected void done() {
                try {
                    SchemaSnapshot s = get();
                    completionProvider.setSchemaItems(s.tables(), s.columns());
                } catch (Exception ignored) {
                }
            }
        }.execute();
    }

    private record SchemaSnapshot(Set<String> tables, Set<String> columns) {
    }

    public void run() {
        String sql = editor.getText();
        if (sql == null || sql.isBlank()) {
            setState("Nothing to run", false);
            return;
        }
        currentFetchLimit = shell.config().maxRows();
        execute(sql, selectedConnection(), true);
    }

    public void runSelection() {
        String selected = editor.getSelectedText();
        if (selected == null || selected.isBlank()) {
            run();
            return;
        }
        currentFetchLimit = shell.config().maxRows();
        execute(selected, selectedConnection(), true);
    }

    private void execute(String sql, DbConnectionInfo info) {
        execute(sql, info, true);
    }

    private void execute(String sql, DbConnectionInfo info, boolean recordHistory) {
        lastSql = sql;
        lastInfo = info;
        if (worker != null && !worker.isDone()) {
            return;
        }
        if (info == null) {
            shell.showInfo("No connection selected", "Create or select a connection in the toolbar before running SQL.");
            return;
        }
        long seq = ++runSeq;
        setBusy(true);
        setState("Running…", true);
        worker = new SwingWorker<>() {
            @Override
            protected QueryBatch doInBackground() {
                JdbcSession session = shell.ensureConnected(info.id());
                runningSession = session;
                return session.executeScript(sql, currentFetchLimit, shell.config().queryTimeoutSeconds());
            }

            @Override
            protected void done() {
                setBusy(false);
                try {
                    QueryBatch batch = get();
                    if (seq == runSeq) {
                        showBatch(batch, info, sql, runningSession);
                    }
                    if (recordHistory) {
                        shell.config().addHistory(new DbQueryHistoryEntry(
                                info.name(), sql, Instant.now(), batch.durationMs(), batch.success()));
                    }
                    shell.refreshResources();
                    refreshCompletionSchema();
                } catch (java.util.concurrent.CancellationException ce) {
                    setState("Cancelled", false);
                    shell.status("Query cancelled");
                } catch (Exception e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    String msg = cause.getMessage() == null ? cause.toString() : cause.getMessage();
                    setState("Failed", false, true);
                    appendMessage("ERROR: " + msg + "\n");
                    showErrorTab(msg);
                    if (recordHistory) {
                        shell.config().addHistory(new DbQueryHistoryEntry(
                                info.name(), sql, Instant.now(), 0, false));
                    }
                    shell.status("Query failed: " + msg);
                }
            }
        };
        worker.execute();
    }

    public void explain() {
        DbConnectionInfo info = selectedConnection();
        if (info == null) {
            shell.showInfo("No connection selected", "Select a connection first.");
            return;
        }
        String selected = editor.getSelectedText();
        String raw = selected != null && !selected.isBlank() ? selected : editor.getText();
        List<String> stmts = SqlScriptSplitter.split(raw);
        if (stmts.isEmpty()) {
            setState("Nothing to explain", false);
            return;
        }
        JdbcSession session = shell.connectedSession(info.id());
        String explainSql;
        if (session != null && session.provider() != null) {
            explainSql = session.provider().explainSql(stmts.get(0));
        } else {
            explainSql = "EXPLAIN " + stmts.get(0);
        }
        currentFetchLimit = shell.config().maxRows();
        execute(explainSql, info, true);
    }

    public void loadMore() {
        if (lastSql == null || lastInfo == null) {
            return;
        }
        currentFetchLimit = Math.max(shell.config().maxRows(), currentFetchLimit * 2);
        execute(lastSql, lastInfo, false);
    }

    public void stop() {
        JdbcSession s = runningSession;
        if (s != null) {
            s.cancel();
            setState("Cancelling…", true);
        }
        if (worker != null && !worker.isDone()) {
            worker.cancel(true);
            setBusy(false);
            setState("Cancelled", false);
        }
    }

    private void setBusy(boolean busy) {
        runButton.setEnabled(!busy);
        stopButton.setEnabled(busy);
    }

    private void setState(String text, boolean running) {
        setState(text, running, false);
    }

    private void setState(String text, boolean running, boolean error) {
        stateLabel.setText(text);
        stateLabel.setForeground(error ? DbTheme.danger() : running ? DbTheme.accent() : DbTheme.textMuted());
    }

    private void appendMessage(String msg) {
        messagesArea.append(msg);
        messagesArea.setCaretPosition(messagesArea.getDocument().getLength());
    }

    private void showBatch(QueryBatch batch, DbConnectionInfo info, String sql, JdbcSession session) {
        currentResult = null;
        for (QueryResultSet r : batch.results()) {
            if (r.hasResultSet()) {
                currentResult = r;
            }
        }
        if (currentResult == null && !batch.results().isEmpty()) {
            currentResult = batch.results().get(batch.results().size() - 1);
        }
        messagesArea.setText("");
        appendMessage("Connection: " + info.name() + " (" + info.url() + ")\n");
        appendMessage("Executed " + batch.statementCount() + " statement(s) in " + DbUi.formatDuration(batch.durationMs()) + "\n\n");
        while (resultsTabs.getTabCount() > 1) {
            resultsTabs.removeTabAt(0);
        }
        for (int i = 0; i < batch.results().size(); i++) {
            QueryResultSet r = batch.results().get(i);
            String label = "Result " + (i + 1);
            JComponent comp;
            if (r.hasResultSet()) {
                comp = new ResultTablePanel(shell, session, r, r.truncated() ? this::loadMore : null);
                label = "Result " + (i + 1) + "  (" + r.rowCount() + ")";
                appendMessage("[" + (i + 1) + "] " + firstLine(r.statement()) + "  →  "
                        + r.rowCount() + " row(s) in " + DbUi.formatDuration(r.durationMs())
                        + (r.truncated() ? " (truncated)" : "") + "\n");
            } else if (r.message() != null && r.updateCount() < 0) {
                comp = messagePane(r.message(), true);
                label = "Error";
                appendMessage("[" + (i + 1) + "] " + firstLine(r.statement()) + "  →  " + r.message() + "\n");
            } else {
                comp = messagePane(r.message(), false);
                label = r.updateCount() >= 0 ? "Update  (" + r.updateCount() + ")" : "Statement";
                appendMessage("[" + (i + 1) + "] " + firstLine(r.statement()) + "  →  " + r.message()
                        + " in " + DbUi.formatDuration(r.durationMs()) + "\n");
            }
            resultsTabs.insertTab(label, null, comp, null, resultsTabs.getTabCount() - 1);
        }
        if (batch.success()) {
            String summary = batch.statementCount() + " statement(s) · " + batch.totalRows() + " row(s) · "
                    + DbUi.formatDuration(batch.durationMs());
            setState(summary, false);
            shell.status(summary + " · " + info.name());
        } else {
            setState("Query failed", false, true);
            appendMessage("\nERROR: " + batch.error() + "\n");
            shell.status("Query failed: " + batch.error());
        }
        if (resultsTabs.getTabCount() > 0) {
            resultsTabs.setSelectedIndex(0);
        }
    }

    private static String firstLine(String sql) {
        if (sql == null) {
            return "";
        }
        String flat = sql.replaceAll("\\s+", " ").trim();
        return flat.length() > 70 ? flat.substring(0, 67) + "…" : flat;
    }

    private JComponent messagePane(String message, boolean error) {
        JPanel p = new JPanel(new BorderLayout(10, 0));
        p.setBackground(DbTheme.surface());
        p.setBorder(new EmptyBorder(18, 18, 18, 18));
        JLabel icon = new JLabel(DbIcons.of(error ? DbIcons.Kind.WARNING : DbIcons.Kind.INFO, 22,
                error ? DbTheme.danger() : DbTheme.accent()));
        p.add(icon, BorderLayout.WEST);
        JTextArea area = new JTextArea(message == null ? "" : message);
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setOpaque(false);
        area.setForeground(error ? DbTheme.danger() : DbTheme.text());
        area.setFont(DbFonts.ui(Font.PLAIN, 13f));
        area.setBorder(new EmptyBorder(2, 0, 0, 0));
        p.add(area, BorderLayout.CENTER);
        return p;
    }

    private void showErrorTab(String message) {
        while (resultsTabs.getTabCount() > 1) {
            resultsTabs.removeTabAt(0);
        }
        resultsTabs.insertTab("Error", null, messagePane(message, true), null, 0);
        resultsTabs.setSelectedIndex(0);
    }

    public void formatSql() {
        String selected = editor.getSelectedText();
        if (selected != null && !selected.isBlank()) {
            String formatted = SqlFormatter.format(selected);
            editor.replaceSelection(formatted);
        } else {
            int caret = editor.getCaretPosition();
            String formatted = SqlFormatter.format(editor.getText());
            editor.setText(formatted);
            editor.setCaretPosition(Math.min(caret, editor.getDocument().getLength()));
        }
        setState("Formatted", false);
        shell.status("SQL formatted");
    }

    public void commit() {
        runTransaction("commit");
    }

    public void rollback() {
        runTransaction("rollback");
    }

    private void runTransaction(String action) {
        DbConnectionInfo info = selectedConnection();
        if (info == null) {
            shell.showInfo("No connection selected", "Select a connection first.");
            return;
        }
        setBusy(true);
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws Exception {
                JdbcSession session = shell.ensureConnected(info.id());
                if (action.equals("commit")) {
                    session.commit();
                } else {
                    session.rollback();
                }
                return null;
            }

            @Override
            protected void done() {
                setBusy(false);
                try {
                    get();
                    setState(action.equals("commit") ? "Committed" : "Rolled back", false);
                    shell.status(action.equals("commit") ? "Transaction committed" : "Transaction rolled back");
                } catch (Exception e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    shell.showError("Transaction failed", cause.getMessage(), cause);
                    setState("Transaction failed", false, true);
                }
            }
        }.execute();
    }

    public boolean save() {
        if (filePath == null) {
            return saveAs();
        }
        try {
            Files.writeString(filePath, editor.getText(), StandardCharsets.UTF_8);
            dirty = false;
            fireStateChanged();
            shell.config().addRecentFile(filePath.toAbsolutePath().toString());
            shell.status("Saved " + filePath);
            return true;
        } catch (IOException e) {
            shell.showError("Save failed", e.getMessage(), e);
            return false;
        }
    }

    public boolean saveAs() {
        JFileChooser chooser = new JFileChooser(shell.config().lastDirectory());
        chooser.setFileFilter(new FileNameExtensionFilter("SQL files (*.sql)", "sql"));
        chooser.setSelectedFile(new java.io.File(filePath == null ? "query.sql" : filePath.getFileName().toString()));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return false;
        }
        Path target = chooser.getSelectedFile().toPath();
        if (!target.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".sql")) {
            target = target.resolveSibling(target.getFileName() + ".sql");
        }
        filePath = target;
        title = target.getFileName().toString();
        shell.config().lastDirectory(target.toAbsolutePath().getParent().toString());
        return save();
    }

    public boolean confirmClose() {
        if (!dirty) {
            return true;
        }
        int r = JOptionPane.showConfirmDialog(this,
                "'" + title + "' has unsaved changes.\nSave before closing?",
                "Unsaved changes", JOptionPane.YES_NO_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
        if (r == JOptionPane.CANCEL_OPTION || r == JOptionPane.CLOSED_OPTION) {
            return false;
        }
        if (r == JOptionPane.YES_OPTION) {
            return save();
        }
        return true;
    }

    public QueryResultSet currentResult() {
        return currentResult;
    }

    public String selectedConnectionId() {
        DbConnectionInfo c = selectedConnection();
        return c == null ? null : c.id();
    }

    public JdbcSession currentSession() {
        DbConnectionInfo c = selectedConnection();
        if (c == null) {
            return null;
        }
        return shell.connectedSession(c.id());
    }

    public void focusEditor() {
        editor.requestFocusInWindow();
    }

    public void undo() {
        editor.undoLastAction();
    }

    public void redo() {
        editor.redoLastAction();
    }

    public void cut() {
        editor.cut();
    }

    public void copy() {
        editor.copy();
    }

    public void paste() {
        editor.paste();
    }

    public void selectAll() {
        editor.selectAll();
    }

    public void dispose() {
        DbTheme.removeChangeListener(themeListener);
        try {
            autoCompletion.uninstall();
        } catch (RuntimeException ignored) {
        }
        if (worker != null && !worker.isDone()) {
            worker.cancel(true);
        }
    }

    private void applyTheme() {
        try {
            String resource = DbTheme.isDark()
                    ? "/org/fife/ui/rsyntaxtextarea/themes/dark.xml"
                    : "/org/fife/ui/rsyntaxtextarea/themes/idea.xml";
            try (java.io.InputStream in = SqlEditorPanel.class.getResourceAsStream(resource)) {
                if (in != null) {
                    Theme.load(in).apply(editor);
                }
            }
        } catch (Throwable ignored) {
        }
        editor.setFont(DbFonts.mono(Font.PLAIN, shell.config().editorFontSize()));
        editor.setBackground(DbTheme.surfaceSunken());
        editor.setForeground(DbTheme.text());
        editor.setCaretColor(DbTheme.accent());
        editor.setCurrentLineHighlightColor(new Color(DbTheme.accent().getRed(), DbTheme.accent().getGreen(), DbTheme.accent().getBlue(), 20));
        editor.setSelectionColor(DbTheme.selection());
        editor.setSelectedTextColor(DbTheme.text());
        editor.setTabSize(shell.config().editorTabSize());
        editor.setLineWrap(shell.config().editorLineWrap());
        editor.setWrapStyleWord(shell.config().editorLineWrap());
        editorScroll.getGutter().setBackground(DbTheme.surface());
        editorScroll.getGutter().setLineNumberColor(DbTheme.textFaint());
        editorScroll.getGutter().setCurrentLineNumberColor(DbTheme.accent());
        editorScroll.setBorder(BorderFactory.createEmptyBorder());
        findBar.setBackground(DbTheme.surfaceRaised());
        matchCaseCheck.setForeground(DbTheme.text());
        messagesArea.setBackground(DbTheme.surfaceSunken());
        messagesArea.setForeground(DbTheme.text());
        messagesArea.setFont(DbFonts.mono(Font.PLAIN, 12f));
        stateLabel.setForeground(DbTheme.textMuted());
        repaint();
    }
}
