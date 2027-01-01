package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.config.DbConfig;
import net.thevpc.dbclient.core.model.DbConnectionInfo;
import net.thevpc.dbclient.core.model.DbQueryHistoryEntry;
import net.thevpc.dbclient.core.session.JdbcQueryCursor;
import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.core.session.QueryBatch;
import net.thevpc.dbclient.core.session.QueryResultSet;
import net.thevpc.dbclient.core.session.ResultColumn;
import net.thevpc.dbclient.core.session.TableColumn;
import net.thevpc.dbclient.core.session.TableInfo;
import net.thevpc.dbclient.core.sql.DbDialect;
import net.thevpc.dbclient.core.sql.DbDialects;
import net.thevpc.dbclient.core.sql.SqlVariables;
import net.thevpc.dbclient.core.sql.SqlFormatter;
import net.thevpc.dbclient.core.sql.SqlLinter;
import net.thevpc.dbclient.core.sql.SqlScriptSplitter;
import net.thevpc.dbclient.desktop.api.DbResultViewProvider;
import net.thevpc.dbclient.desktop.api.DbShell;
import net.thevpc.dbclient.desktop.api.DbSqlActionContext;
import net.thevpc.dbclient.desktop.api.DbSqlEditorAction;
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
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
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
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** SQL editor tab with toolbar, completion, find/replace, explain plan and results pane. */
public final class SqlEditorPanel extends JPanel {
    private final DbShell shell;
    private final RSyntaxTextArea editor;
    private final RTextScrollPane editorScroll;
    private final JPanel editorWrapper = new JPanel(new BorderLayout());
    private final JPanel contentArea = new JPanel(new BorderLayout());
    private JPanel resultsPane;
    private JSplitPane resultSplit;
    private JTabbedPane layoutTabs;
    private JButton layoutButton;
    private final JPanel findBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 4));
    private final JTextField findField = new JTextField(18);
    private final JTextField replaceField = new JTextField(18);
    private final JCheckBox matchCaseCheck = new JCheckBox(DbI18n.tr("Match case"));
    private final JCheckBox regexCheck = new JCheckBox(DbI18n.tr("Regex"));
    private final JCheckBox wholeWordCheck = new JCheckBox(DbI18n.tr("Whole word"));
    private final JLabel replaceLabel = DbUi.mutedLabel("Replace");
    private final SqlCompletionProvider completionProvider = new SqlCompletionProvider();
    private final AutoCompletion autoCompletion;
    private final JComboBox<DbConnectionInfo> connectionCombo = new JComboBox<>();
    private final JTabbedPane resultsTabs = new JTabbedPane();
    private final JTextArea messagesArea = new JTextArea();
    private final JLabel stateLabel = new JLabel(DbI18n.tr("Ready"));
    private final JButton runButton;
    private final JButton stopButton;
    private final Runnable themeListener = this::applyTheme;
    private String title;
    private Path filePath;
    private boolean dirty;
    private boolean loading;
    private Runnable onStateChanged;
    private SwingWorker<ExecOutcome, Void> worker;
    private volatile JdbcSession runningSession;
    private volatile QueryResultSet currentResult;
    private long runSeq;
    private String lastSql;
    private DbConnectionInfo lastInfo;
    private int currentFetchLimit;
    private final Map<String, String> parameterValues = new java.util.HashMap<>();
    private JdbcQueryCursor activeCursor;
    private List<Object[]> cursorRows = new ArrayList<>();
    private List<ResultColumn> cursorColumns = List.of();
    private String cursorSql;
    private String cursorInfoName;

    private static final class ExecOutcome {
        final QueryBatch batch;
        final JdbcQueryCursor cursor;

        ExecOutcome(QueryBatch batch, JdbcQueryCursor cursor) {
            this.batch = batch;
            this.cursor = cursor;
        }
    }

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
        JButton runStatement = DbUi.button("Statement", DbIcons.Kind.CODE, "Execute the statement at the cursor (Ctrl+Shift+Enter)", this::runStatement);
        JButton runSelection = DbUi.button("Selection", DbIcons.Kind.QUERY, "Execute selected SQL only", this::runSelection);
        stopButton = DbUi.button(null, DbIcons.Kind.STOP, "Cancel running query", this::stop);
        stopButton.setText("");
        stopButton.setEnabled(false);
        JButton explainButton = DbUi.iconButton(DbIcons.Kind.INFO, "Explain plan (Ctrl+E)", this::explain);
        JButton outlineButton = DbUi.iconButton(DbIcons.Kind.CODE, "Statement outline", this::showOutline);
        JButton templatesButton = DbUi.iconButton(DbIcons.Kind.FILE, "SQL templates and bookmarks", this::showTemplates);
        JButton formatButton = DbUi.iconButton(DbIcons.Kind.FORMAT, "Format SQL (Shift+Ctrl+F)", this::formatSql);
        JButton lintButton = DbUi.iconButton(DbIcons.Kind.CHECK, "Lint SQL for common issues", this::lintSql);
        layoutButton = DbUi.iconButton(DbIcons.Kind.ROWS, "Result layout: bottom / right / tabs", this::cycleResultLayout);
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
        left.add(runStatement);
        left.add(runSelection);
        left.add(stopButton);
        left.add(Box.createHorizontalStrut(4));
        left.add(explainButton);
        left.add(outlineButton);
        left.add(templatesButton);
        left.add(formatButton);
        left.add(lintButton);
        left.add(layoutButton);
        left.add(commitButton);
        left.add(rollbackButton);
        if (!shell.registry().extensions(DbSqlEditorAction.class).isEmpty()) {
            JButton more = DbUi.iconButton(DbIcons.Kind.PLUG, "Plugin SQL editor actions", () -> showPluginActions());
            left.add(more);
        }
        toolbar.add(left, BorderLayout.WEST);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        right.setOpaque(false);
        right.add(DbUi.mutedLabel("Connection"));
        connectionCombo.setPreferredSize(new Dimension(210, 28));
        connectionCombo.setMaximumRowCount(16);
        connectionCombo.setRenderer(new javax.swing.DefaultListCellRenderer() {
            @Override
            public java.awt.Component getListCellRendererComponent(javax.swing.JList<?> list, Object value,
                                                                  int index, boolean isSelected, boolean cellHasFocus) {
                java.awt.Component c = super.getListCellRendererComponent(list,
                        value instanceof DbConnectionInfo info ? info.displayLabel() : value,
                        index, isSelected, cellHasFocus);
                if (value instanceof DbConnectionInfo info) {
                    setIcon(DbIcons.of(DbIcons.Kind.DATABASE, 13, DbUi.connectionColor(info.colorTag())));
                    setToolTipText(info.routeLabel() + " — " + info.url());
                }
                return c;
            }
        });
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

        resultsPane = buildResultsPane();
        add(contentArea, BorderLayout.CENTER);
        applyResultLayout();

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
        regexCheck.setOpaque(false);
        regexCheck.setFont(DbFonts.ui(Font.PLAIN, 11.5f));
        wholeWordCheck.setOpaque(false);
        wholeWordCheck.setFont(DbFonts.ui(Font.PLAIN, 11.5f));
        replaceLabel.setFont(DbFonts.ui(Font.PLAIN, 11.5f));
        findBar.add(DbUi.label("Find"));
        findBar.add(findField);
        findBar.add(replaceLabel);
        findBar.add(replaceField);
        findBar.add(matchCaseCheck);
        findBar.add(regexCheck);
        findBar.add(wholeWordCheck);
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


    /** Prompts for a line number and moves the caret to that line. */
    public void goToLine() {
        String text = editor.getText();
        int currentLine = 1;
        int caret = Math.min(editor.getCaretPosition(), text.length());
        for (int i = 0; i < caret; i++) {
            if (text.charAt(i) == '\n') {
                currentLine++;
            }
        }
        String input = (String) javax.swing.JOptionPane.showInputDialog(this,
                DbI18n.tr("Line number:"), DbI18n.tr("Go to Line"),
                javax.swing.JOptionPane.QUESTION_MESSAGE, null, null, Integer.toString(currentLine));
        if (input == null || input.isBlank()) {
            return;
        }
        int line;
        try {
            line = Integer.parseInt(input.trim());
        } catch (NumberFormatException e) {
            shell.status(DbI18n.tr("Invalid line number"));
            return;
        }
        int lineCount = 1;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                lineCount++;
            }
        }
        if (line < 1 || line > lineCount) {
            shell.status(DbI18n.tr("Invalid line number"));
            return;
        }
        int offset = 0;
        int current = 1;
        while (current < line) {
            int nl = text.indexOf('\n', offset);
            if (nl < 0) {
                break;
            }
            offset = nl + 1;
            current++;
        }
        editor.setCaretPosition(Math.min(offset, text.length()));
        editor.requestFocusInWindow();
        setState("Line " + line + " / " + lineCount, false);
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

    /** Applies editor line-wrap behavior immediately (used by settings/menu toggles). */
    public void setLineWrap(boolean wrap) {
        editor.setLineWrap(wrap);
        editor.setWrapStyleWord(wrap);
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
        ctx.setRegularExpression(regexCheck.isSelected());
        ctx.setWholeWord(wholeWordCheck.isSelected());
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
        try {
            SearchResult res = SearchEngine.find(editor, ctx);
            setState(res.wasFound() ? "Match found" + (res.isWrapped() ? " (wrapped)" : "") : "No more matches", false);
        } catch (RuntimeException ex) {
            setState(DbI18n.tr("Invalid regular expression"), false);
        }
    }

    private void replaceOne() {
        if (findField.getText().isEmpty()) {
            return;
        }
        SearchContext ctx = currentSearchContext();
        ctx.setReplaceWith(replaceField.getText());
        try {
            SearchResult res = SearchEngine.replace(editor, ctx);
            setState(res.wasFound() ? "Replaced" : "No match to replace", false);
        } catch (RuntimeException ex) {
            setState(DbI18n.tr("Invalid regular expression"), false);
        }
    }

    private void replaceAll() {
        if (findField.getText().isEmpty()) {
            return;
        }
        SearchContext ctx = currentSearchContext();
        ctx.setReplaceWith(replaceField.getText());
        try {
            SearchResult res = SearchEngine.replaceAll(editor, ctx);
            setState("Replaced " + res.getCount() + " occurrence(s)", false);
            shell.status("Replaced " + res.getCount() + " occurrence(s)");
        } catch (RuntimeException ex) {
            setState(DbI18n.tr("Invalid regular expression"), false);
        }
    }

    private void showPluginActions() {
        java.util.List<DbSqlEditorAction> actions = shell.registry().extensions(DbSqlEditorAction.class);
        if (actions.isEmpty()) {
            return;
        }
        JPopupMenu menu = new JPopupMenu();
        DbConnectionInfo info = selectedConnection();
        String connId = info == null ? null : info.id();
        JdbcSession session = connId == null ? null : shell.connectedSession(connId);
        String sel = editor.getSelectedText();
        DbSqlActionContext ctx = new DbSqlActionContext(shell, session, connId,
                editor.getText(), sel == null ? "" : sel, currentResult);
        for (DbSqlEditorAction action : actions) {
            JMenuItem item = new JMenuItem(DbI18n.tr(action.label()));
            item.setIcon(DbIcons.byKey(action.iconKey(), 14));
            if (!action.description().isBlank()) {
                item.setToolTipText(DbI18n.tr(action.description()));
            }
            item.setEnabled(action.isEnabled(ctx));
            item.addActionListener(e -> {
                try {
                    action.run(ctx);
                } catch (RuntimeException ex) {
                    shell.showError("Plugin action failed", action.label(), ex);
                }
            });
            menu.add(item);
        }
        menu.show(this, 8, 36);
    }

    /** Rebuilds the editor/result split according to the configured layout. */
    public void applyResultLayout() {
        if (contentArea == null || resultsPane == null) {
            return;
        }
        contentArea.removeAll();
        if (resultSplit != null) {
            resultSplit.remove(editorWrapper);
            resultSplit.remove(resultsPane);
        }
        if (layoutTabs != null) {
            layoutTabs.remove(editorWrapper);
            layoutTabs.remove(resultsPane);
        }
        String layout = shell.config().resultLayout();
        if ("right".equals(layout)) {
            resultSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, editorWrapper, resultsPane);
            resultSplit.setResizeWeight(0.5);
            resultSplit.setBorder(BorderFactory.createEmptyBorder());
            resultSplit.setDividerSize(6);
            resultSplit.setContinuousLayout(true);
            contentArea.add(resultSplit, BorderLayout.CENTER);
        } else if ("tabs".equals(layout)) {
            layoutTabs = new JTabbedPane();
            layoutTabs.addTab(DbI18n.tr("SQL"), editorWrapper);
            layoutTabs.addTab(DbI18n.tr("Results"), resultsPane);
            contentArea.add(layoutTabs, BorderLayout.CENTER);
        } else {
            resultSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, editorWrapper, resultsPane);
            resultSplit.setResizeWeight(0.46);
            resultSplit.setBorder(BorderFactory.createEmptyBorder());
            resultSplit.setDividerSize(6);
            resultSplit.setContinuousLayout(true);
            contentArea.add(resultSplit, BorderLayout.CENTER);
        }
        if (layoutButton != null) {
            layoutButton.setToolTipText("Result layout: " + layout + " (click to cycle)");
        }
        contentArea.revalidate();
        contentArea.repaint();
    }

    private void cycleResultLayout() {
        String current = shell.config().resultLayout();
        String next = switch (current) {
            case "bottom" -> "right";
            case "right" -> "tabs";
            default -> "bottom";
        };
        shell.config().resultLayout(next);
        for (java.awt.Component c : getParent() == null ? new java.awt.Component[0] : new java.awt.Component[0]) {
            // no-op (kept for clarity); menus refresh on next open
        }
        applyResultLayout();
        shell.status("Result layout: " + next);
    }

    public void lintSql() {
        String selected = editor.getSelectedText();
        String sql = selected != null && !selected.isBlank() ? selected : editor.getText();
        List<SqlLinter.Issue> issues = SqlLinter.lint(sql, currentDialect());
        if (issues.isEmpty()) {
            shell.status("SQL lint: no issues found");
        } else {
            shell.status("SQL lint: " + issues.size() + " issue(s)");
        }
        int base = selected != null && !selected.isBlank() ? Math.max(0, editor.getSelectionStart()) : 0;
        new SqlLintDialog(javax.swing.SwingUtilities.getWindowAncestor(this), sql, issues,
                offset -> {
                    int pos = Math.min(editor.getDocument().getLength(), base + offset);
                    editor.setCaretPosition(pos);
                    editor.requestFocusInWindow();
                }).setVisible(true);
    }

    private JPanel buildResultsPane() {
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
        editor.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_G, java.awt.event.InputEvent.CTRL_DOWN_MASK), "dbclient.gotoLine");
        editor.getActionMap().put("dbclient.gotoLine", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                goToLine();
            }
        });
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
        editor.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER,
                java.awt.event.InputEvent.CTRL_DOWN_MASK | java.awt.event.InputEvent.SHIFT_DOWN_MASK), "dbclient.runStatement");
        editor.getActionMap().put("dbclient.runStatement", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                runStatement();
            }
        });
        editor.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_F9, 0), "dbclient.runStatement");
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
        bindEditorAction(KeyStroke.getKeyStroke(KeyEvent.VK_SLASH, java.awt.event.InputEvent.CTRL_DOWN_MASK),
                "dbclient.comment", this::toggleComment);
        bindEditorAction(KeyStroke.getKeyStroke(KeyEvent.VK_D, java.awt.event.InputEvent.CTRL_DOWN_MASK),
                "dbclient.duplicate", this::duplicateLineOrSelection);
        bindEditorAction(KeyStroke.getKeyStroke(KeyEvent.VK_DELETE, java.awt.event.InputEvent.SHIFT_DOWN_MASK),
                "dbclient.deleteLine", this::deleteLine);
        bindEditorAction(KeyStroke.getKeyStroke(KeyEvent.VK_L, java.awt.event.InputEvent.CTRL_DOWN_MASK),
                "dbclient.selectLine", this::selectLine);
        bindEditorAction(KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, java.awt.event.InputEvent.CTRL_DOWN_MASK | java.awt.event.InputEvent.SHIFT_DOWN_MASK),
                "dbclient.selectStatement", this::selectStatement);
    }

    private void bindEditorAction(KeyStroke key, String name, Runnable action) {
        editor.getInputMap().put(key, name);
        editor.getActionMap().put(name, new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                action.run();
            }
        });
    }

    public void toggleComment() {
        String text = editor.getText();
        int selStart = editor.getSelectionStart();
        int selEnd = editor.getSelectionEnd();
        int start = text.lastIndexOf('\n', Math.max(0, selStart - 1)) + 1;
        int end = text.indexOf('\n', Math.max(selEnd, selStart));
        if (end < 0) {
            end = text.length();
        }
        if (selEnd == text.length() && selStart == selEnd) {
            end = text.length();
        }
        String block = text.substring(start, end);
        String[] lines = block.split("\n", -1);
        boolean allCommented = true;
        for (String line : lines) {
            String t = line.stripLeading();
            if (!t.isEmpty() && !t.startsWith("--")) {
                allCommented = false;
                break;
            }
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            if (allCommented) {
                int idx = line.indexOf("--");
                if (idx >= 0) {
                    int after = idx + 2;
                    if (after < line.length() && line.charAt(after) == ' ') {
                        after++;
                    }
                    line = line.substring(0, idx) + line.substring(after);
                }
            } else {
                line = "-- " + line;
            }
            sb.append(line);
            if (i + 1 < lines.length) {
                sb.append('\n');
            }
        }
        editor.replaceRange(sb.toString(), start, end);
        editor.select(start, start + sb.length());
    }

    public void duplicateLineOrSelection() {
        String selected = editor.getSelectedText();
        if (selected != null && !selected.isEmpty()) {
            int start = editor.getSelectionStart();
            editor.replaceSelection(selected + selected);
            editor.select(start, start + selected.length() * 2);
            return;
        }
        String text = editor.getText();
        int caret = editor.getCaretPosition();
        int start = text.lastIndexOf('\n', Math.max(0, caret - 1)) + 1;
        int end = text.indexOf('\n', caret);
        if (end < 0) {
            end = text.length();
        }
        String line = text.substring(start, end);
        int insertAt = end;
        editor.insert((end < text.length() ? "\n" + line : line), insertAt);
    }

    public void deleteLine() {
        String text = editor.getText();
        int caret = editor.getCaretPosition();
        int start = text.lastIndexOf('\n', Math.max(0, caret - 1)) + 1;
        int end = text.indexOf('\n', caret);
        if (end >= 0) {
            end++;
        } else {
            end = text.length();
            if (start > 0) {
                start--;
            }
        }
        editor.replaceRange("", start, end);
    }

    public void selectLine() {
        String text = editor.getText();
        int caret = editor.getCaretPosition();
        int start = text.lastIndexOf('\n', Math.max(0, caret - 1)) + 1;
        int end = text.indexOf('\n', caret);
        if (end < 0) {
            end = text.length();
        }
        editor.select(start, end);
    }

    public void selectStatement() {
        String text = editor.getText();
        SqlScriptSplitter.StatementSpan span = SqlScriptSplitter.statementAt(text, editor.getCaretPosition(), currentDialect());
        if (span == null) {
            editor.selectAll();
        } else {
            editor.select(Math.max(0, span.start()), Math.min(text.length(), span.end()));
        }
    }

    public void selectWord() {
        String text = editor.getText();
        int caret = editor.getCaretPosition();
        int start = caret;
        int end = caret;
        while (start > 0 && isWordChar(text.charAt(start - 1))) {
            start--;
        }
        while (end < text.length() && isWordChar(text.charAt(end))) {
            end++;
        }
        editor.select(start, end);
    }

    private static boolean isWordChar(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == '$';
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
            completionProvider.setMetadata(DbDialects.generic(), List.of());
            return;
        }
        JdbcSession session = shell.connectedSession(id);
        if (session == null) {
            completionProvider.setMetadata(DbDialects.generic(), List.of());
            return;
        }
        new SwingWorker<SchemaSnapshot, Void>() {
            @Override
            protected SchemaSnapshot doInBackground() {
                List<SqlCompletionProvider.TableDef> defs = new ArrayList<>();
                DbDialect dialect = session.dialect();
                try {
                    List<TableInfo> list = session.tables();
                    int tableCount = 0;
                    int totalCols = 0;
                    for (TableInfo t : list) {
                        if (tableCount++ >= 160) {
                            break;
                        }
                        List<String> cols = new ArrayList<>();
                        if (totalCols < 1500) {
                            try {
                                for (TableColumn c : session.columns(t.catalog(), t.schema(), t.name())) {
                                    cols.add(c.name());
                                    totalCols++;
                                    if (totalCols >= 1500) {
                                        break;
                                    }
                                }
                            } catch (RuntimeException ignored) {
                            }
                        }
                        defs.add(new SqlCompletionProvider.TableDef(t.schema(), t.name(), List.copyOf(cols)));
                    }
                } catch (RuntimeException ignored) {
                }
                return new SchemaSnapshot(dialect, defs);
            }

            @Override
            protected void done() {
                try {
                    SchemaSnapshot s = get();
                    completionProvider.setMetadata(s.dialect(), s.tables());
                } catch (Exception ignored) {
                }
            }
        }.execute();
    }

    private record SchemaSnapshot(DbDialect dialect, List<SqlCompletionProvider.TableDef> tables) {
    }

    public void run() {
        String sql = editor.getText();
        if (sql == null || sql.isBlank()) {
            setState("Nothing to run", false);
            return;
        }
        String prepared = prepareSql(sql);
        if (prepared == null) {
            return;
        }
        if (!confirmDestructive(prepared)) {
            return;
        }
        currentFetchLimit = shell.config().maxRows();
        execute(prepared, selectedConnection(), true);
    }

    public void runSelection() {
        String selected = editor.getSelectedText();
        if (selected == null || selected.isBlank()) {
            run();
            return;
        }
        String prepared = prepareSql(selected);
        if (prepared == null) {
            return;
        }
        if (!confirmDestructive(prepared)) {
            return;
        }
        currentFetchLimit = shell.config().maxRows();
        execute(prepared, selectedConnection(), true);
    }

    /** Executes the SQL statement under the caret (or the selection when present). */
    public void runStatement() {
        String selected = editor.getSelectedText();
        if (selected != null && !selected.isBlank()) {
            runSelection();
            return;
        }
        String text = editor.getText();
        if (text == null || text.isBlank()) {
            setState("Nothing to run", false);
            return;
        }
        SqlScriptSplitter.StatementSpan span = SqlScriptSplitter.statementAt(
                text, editor.getCaretPosition(), currentDialect());
        if (span == null || span.sql() == null || span.sql().isBlank()) {
            setState("No statement at cursor", false);
            return;
        }
        String prepared = prepareSql(span.sql());
        if (prepared == null) {
            return;
        }
        if (!confirmDestructive(prepared)) {
            return;
        }
        currentFetchLimit = shell.config().maxRows();
        execute(prepared, selectedConnection(), true);
    }

    /** Shows the substituted SQL for the current statement/selection without executing it. */
    public void previewParameters() {
        String selected = editor.getSelectedText();
        String target;
        if (selected != null && !selected.isBlank()) {
            target = selected;
        } else {
            SqlScriptSplitter.StatementSpan span = SqlScriptSplitter.statementAt(
                    editor.getText(), editor.getCaretPosition(), currentDialect());
            target = span != null && span.sql() != null && !span.sql().isBlank() ? span.sql() : editor.getText();
        }
        if (target == null || target.isBlank()) {
            shell.status("Nothing to preview");
            return;
        }
        List<String> names = SqlVariables.findNames(target);
        if (names.isEmpty()) {
            shell.status("No SQL parameters in current statement");
            return;
        }
        SqlParametersDialog dlg = new SqlParametersDialog(
                javax.swing.SwingUtilities.getWindowAncestor(this), names, parameterValues);
        Map<String, String> values = dlg.open();
        if (values == null) {
            return;
        }
        parameterValues.putAll(values);
        String substituted = SqlVariables.substitute(target, values);
        new SqlPreviewDialog(javax.swing.SwingUtilities.getWindowAncestor(this), substituted, () -> {
            if (!confirmDestructive(substituted)) {
                return;
            }
            currentFetchLimit = shell.config().maxRows();
            execute(substituted, selectedConnection(), true);
        }).setVisible(true);
    }

    private String prepareSql(String sql) {
        List<String> names = SqlVariables.findNames(sql);
        if (names.isEmpty()) {
            return sql;
        }
        SqlParametersDialog dlg = new SqlParametersDialog(
                javax.swing.SwingUtilities.getWindowAncestor(this), names, parameterValues);
        Map<String, String> values = dlg.open();
        if (values == null) {
            return null;
        }
        parameterValues.putAll(values);
        return SqlVariables.substitute(sql, values);
    }

    private boolean confirmDestructive(String sql) {
        if (!shell.config().confirmDestructive()) {
            return true;
        }
        boolean destructive = false;
        for (String stmt : SqlScriptSplitter.split(sql, currentDialect())) {
            String t = stmt.replaceAll("(?s)/\\*.*?\\*/", " ").replaceAll("--[^\\n]*", " ").trim();
            if (t.isEmpty()) {
                continue;
            }
            String first = t.split("\\s+", 2)[0].toUpperCase(java.util.Locale.ROOT);
            if (first.equals("DROP") || first.equals("TRUNCATE") || first.equals("ALTER")
                    || first.equals("DELETE") || first.equals("UPDATE")) {
                destructive = true;
                break;
            }
        }
        if (!destructive) {
            return true;
        }
        DbConnectionInfo info = selectedConnection();
        if (info != null && info.readOnly()) {
            shell.showInfo(DbI18n.tr("Read-only connection"), DbI18n.tr("Connection '%s' is marked read-only.", info.name()));
            return false;
        }
        return shell.confirm("Confirm destructive SQL", "This script contains destructive statements (DROP/TRUNCATE/ALTER/DELETE/UPDATE).\nContinue?");
    }

    public void insertAtCaret(String text) {
        if (text == null) {
            return;
        }
        String selected = editor.getSelectedText();
        if (selected != null && !selected.isEmpty()) {
            editor.replaceSelection(text);
        } else {
            int pos = editor.getCaretPosition();
            editor.insert(text, pos);
            editor.setCaretPosition(pos + text.length());
        }
        editor.requestFocusInWindow();
    }

    public void addSelectionBookmark() {
        String selected = editor.getSelectedText();
        if (selected == null || selected.isBlank()) {
            shell.showInfo(DbI18n.tr("SQL Bookmark"), DbI18n.tr("Select some SQL text first."));
            return;
        }
        String name = (String) JOptionPane.showInputDialog(this,
                "Bookmark name:", "Add SQL Bookmark", JOptionPane.QUESTION_MESSAGE,
                null, null, "My Query");
        if (name == null || name.isBlank()) {
            return;
        }
        shell.config().addSqlBookmark(name.trim(), selected);
        shell.status("Saved SQL bookmark '" + name.trim() + "'");
    }

    private void showTemplates() {
        JPopupMenu menu = new JPopupMenu();
        java.util.LinkedHashMap<String, String> builtins = new java.util.LinkedHashMap<>();
        builtins.put("SELECT", "SELECT *\nFROM \nWHERE ;");
        builtins.put("INSERT", "INSERT INTO  ()\nVALUES ();");
        builtins.put("UPDATE", "UPDATE  SET \nWHERE ;");
        builtins.put("DELETE", "DELETE FROM \nWHERE ;");
        builtins.put("CREATE TABLE", "CREATE TABLE  (\n  id INTEGER PRIMARY KEY\n);");
        builtins.put("JOIN", "JOIN  ON  = ");
        builtins.put("WITH CTE", "WITH cte AS (\n  SELECT * FROM \n)\nSELECT * FROM cte;");
        for (Map.Entry<String, String> e : builtins.entrySet()) {
            JMenuItem item = new JMenuItem(e.getKey());
            item.addActionListener(ev -> insertAtCaret(e.getValue()));
            menu.add(item);
        }
        List<DbConfig.SqlBookmark> bookmarks = shell.config().sqlBookmarks();
        if (!bookmarks.isEmpty()) {
            menu.addSeparator();
            JMenu bookmarkMenu = new JMenu(DbI18n.tr("Bookmarks"));
            for (DbConfig.SqlBookmark b : bookmarks) {
                JMenuItem item = new JMenuItem(b.name());
                item.addActionListener(ev -> insertAtCaret(b.sql()));
                bookmarkMenu.add(item);
                JMenuItem remove = new JMenuItem("- " + b.name());
                remove.addActionListener(ev -> {
                    shell.config().removeSqlBookmark(b.name());
                    shell.status("Removed bookmark '" + b.name() + "'");
                });
                // keep menu simple: remove via context? add as submenu item with prefix only if many? skip clutter
            }
            menu.add(bookmarkMenu);
        }
        menu.show(this, 90, 36);
    }

    private void showOutline() {
        List<SqlScriptSplitter.StatementSpan> spans = SqlScriptSplitter.scan(editor.getText(), currentDialect());
        if (spans.isEmpty()) {
            setState("No statements", false);
            return;
        }
        JPopupMenu menu = new JPopupMenu();
        int idx = 1;
        for (SqlScriptSplitter.StatementSpan span : spans) {
            JMenuItem item = new JMenuItem(idx + ". " + firstLine(span.sql()));
            item.addActionListener(e -> {
                editor.select(Math.max(0, span.start()), Math.min(editor.getDocument().getLength(), span.end()));
                editor.requestFocusInWindow();
                setState("Statement " + spanNumber(spans, span) + " selected", false);
            });
            menu.add(item);
            idx++;
        }
        menu.show(this, 60, 36);
    }

    private static int spanNumber(List<SqlScriptSplitter.StatementSpan> spans, SqlScriptSplitter.StatementSpan span) {
        for (int i = 0; i < spans.size(); i++) {
            if (spans.get(i) == span) {
                return i + 1;
            }
        }
        return 1;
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
            shell.showInfo(DbI18n.tr("No connection selected"), DbI18n.tr("Create or select a connection in the toolbar before running SQL."));
            return;
        }
        closeActiveCursor();
        long seq = ++runSeq;
        setBusy(true);
        setState("Running…", true);
        worker = new SwingWorker<>() {
            @Override
            protected ExecOutcome doInBackground() throws Exception {
                JdbcSession session = shell.ensureConnected(info.id());
                runningSession = session;
                List<String> stmts = SqlScriptSplitter.split(sql, session.dialect());
                if (stmts.size() == 1) {
                    int fetchSize = Math.max(50, Math.min(1000, currentFetchLimit));
                    JdbcQueryCursor cur = session.openCursor(stmts.get(0),
                            shell.config().queryTimeoutSeconds(), fetchSize);
                    try {
                        QueryResultSet first = cur.fetch(currentFetchLimit);
                        QueryBatch batch = new QueryBatch(sql, List.of(first), true, null, first.durationMs());
                        if (cur.isUpdate()) {
                            cur.closeQuietly();
                            cur = null;
                        }
                        return new ExecOutcome(batch, cur);
                    } catch (Exception ex) {
                        cur.closeQuietly();
                        throw ex;
                    }
                }
                return new ExecOutcome(session.executeScript(sql, currentFetchLimit,
                        shell.config().queryTimeoutSeconds()), null);
            }

            @Override
            protected void done() {
                setBusy(false);
                try {
                    ExecOutcome out = get();
                    if (seq == runSeq) {
                        JdbcQueryCursor cur = out.cursor;
                        QueryBatch batch = out.batch;
                        QueryResultSet last = batch.lastResult();
                        if (cur != null && !cur.isClosed() && last != null && last.truncated()) {
                            activeCursor = cur;
                            cursorRows = new ArrayList<>(last.rows());
                            cursorColumns = last.columns();
                            cursorSql = last.statement();
                            cursorInfoName = info.name();
                        } else if (cur != null) {
                            cur.closeQuietly();
                        }
                        showBatch(batch, info, sql, runningSession);
                    } else if (out.cursor != null) {
                        out.cursor.closeQuietly();
                    }
                    if (recordHistory) {
                        shell.config().addHistory(new DbQueryHistoryEntry(
                                info.name(), sql, Instant.now(), out.batch.durationMs(), out.batch.success()));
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
                    String hint = DbErrorHints.hint(msg, currentDialect());
                    if (hint != null) {
                        appendMessage("HINT: " + hint + "\n");
                    }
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

    private void closeActiveCursor() {
        JdbcQueryCursor cur = activeCursor;
        activeCursor = null;
        if (cur != null) {
            cur.closeQuietly();
        }
        cursorRows = new ArrayList<>();
        cursorColumns = List.of();
        cursorSql = null;
        cursorInfoName = null;
    }

    private DbDialect currentDialect() {
        JdbcSession s = currentSession();
        return s != null ? s.dialect() : DbDialects.generic();
    }

    public void explain() {
        DbConnectionInfo info = selectedConnection();
        if (info == null) {
            shell.showInfo(DbI18n.tr("No connection selected"), DbI18n.tr("Select a connection first."));
            return;
        }
        String selected = editor.getSelectedText();
        String raw = selected != null && !selected.isBlank() ? selected : editor.getText();
        JdbcSession session = shell.connectedSession(info.id());
        DbDialect d = session != null ? session.dialect() : DbDialects.generic();
        List<String> stmts = SqlScriptSplitter.split(raw, d);
        if (stmts.isEmpty()) {
            setState("Nothing to explain", false);
            return;
        }
        if (!d.supportsExplain()) {
            shell.showInfo(DbI18n.tr("Explain Plan"), DbI18n.tr("Explain plan is not supported for ") + d.id()
                    + " in the generic viewer. Use the native plan command for this database.");
            return;
        }
        String explainSql = d.explainSql(stmts.get(0));
        currentFetchLimit = shell.config().maxRows();
        execute(explainSql, info, true);
    }

    public void loadMore() {
        if (activeCursor != null && !activeCursor.isClosed()) {
            int chunk = Math.max(1, currentFetchLimit);
            currentFetchLimit = Math.max(shell.config().maxRows(), currentFetchLimit * 2);
            setBusy(true);
            setState("Loading more…", true);
            new SwingWorker<QueryResultSet, Void>() {
                @Override
                protected QueryResultSet doInBackground() throws Exception {
                    return activeCursor.fetch(chunk);
                }

                @Override
                protected void done() {
                    setBusy(false);
                    try {
                        QueryResultSet page = get();
                        cursorRows.addAll(page.rows());
                        boolean more = page.truncated();
                        QueryResultSet merged = QueryResultSet.rows(cursorSql, cursorColumns, cursorRows,
                                more, page.durationMs());
                        QueryBatch batch = new QueryBatch(cursorSql, List.of(merged), true, null, page.durationMs());
                        if (!more) {
                            closeActiveCursor();
                        }
                        showBatch(batch, lastInfo, lastSql, runningSession);
                    } catch (Exception e) {
                        Throwable cause = e.getCause() == null ? e : e.getCause();
                        closeActiveCursor();
                        setState("Load failed", false, true);
                        shell.showError("Load more failed", cause.getMessage(), cause);
                    }
                }
            }.execute();
            return;
        }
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
            if (r.hasResultSet()) {
                for (DbResultViewProvider provider : shell.registry().extensions(DbResultViewProvider.class)) {
                    try {
                        if (provider.supports(r)) {
                            JComponent view = provider.createView(shell, session, r);
                            if (view != null) {
                                resultsTabs.insertTab(DbI18n.tr(provider.label()), null, view, null,
                                        resultsTabs.getTabCount() - 1);
                            }
                        }
                    } catch (RuntimeException ignored) {
                    }
                }
            }
        }
        if (!batch.success()) {
            String hint = DbErrorHints.hint(batch.error(), currentDialect());
            if (hint != null) {
                appendMessage("HINT: " + hint + "\n");
            }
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
        if (error) {
            String hint = DbErrorHints.hint(message, currentDialect());
            if (hint != null) {
                message = (message == null ? "" : message) + "\n\nHint: " + hint;
            }
        }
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
        DbDialect d = currentDialect();
        String selected = editor.getSelectedText();
        if (selected != null && !selected.isBlank()) {
            String formatted = SqlFormatter.format(selected, d);
            editor.replaceSelection(formatted);
        } else {
            int caret = editor.getCaretPosition();
            String formatted = SqlFormatter.format(editor.getText(), d);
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
            shell.showInfo(DbI18n.tr("No connection selected"), DbI18n.tr("Select a connection first."));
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
        closeActiveCursor();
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
        regexCheck.setForeground(DbTheme.text());
        wholeWordCheck.setForeground(DbTheme.text());
        messagesArea.setBackground(DbTheme.surfaceSunken());
        messagesArea.setForeground(DbTheme.text());
        messagesArea.setFont(DbFonts.mono(Font.PLAIN, 12f));
        stateLabel.setForeground(DbTheme.textMuted());
        repaint();
    }
}
