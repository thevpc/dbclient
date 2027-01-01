package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.core.session.NativeDbTools;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import javax.swing.border.EmptyBorder;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Window;
import java.io.File;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** Dump / restore dialog backed by native database tools or H2 SCRIPT/RUNSCRIPT. */
public final class DumpRestoreDialog extends JDialog {
    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private final JdbcSession session;
    private final NativeDbTools.ToolStatus status;
    private final JTextField fileField = new JTextField(36);
    private final JLabel toolLabel = DbUi.mutedLabel(" ");
    private final JLabel stateLabel = DbUi.mutedLabel("Ready");
    private final JTextArea logArea = new JTextArea(8, 64);
    private final JButton dumpButton;
    private final JButton restoreButton;
    private final JButton browseButton;

    public DumpRestoreDialog(Window owner, JdbcSession session) {
        super(owner, DbI18n.tr("Dump / Restore"), ModalityType.MODELESS);
        this.session = session;
        this.status = NativeDbTools.status(session == null ? null : session.info());
        setLayout(new BorderLayout());
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBorder(new EmptyBorder(14, 16, 12, 16));
        content.setBackground(DbTheme.surface());
        JLabel title = new JLabel(DbI18n.tr("Dump / Restore")
                + (session == null ? "" : " - " + session.info().name()));
        title.setFont(DbFonts.ui(Font.BOLD, 17f));
        title.setForeground(DbTheme.text());
        content.add(title, BorderLayout.NORTH);

        JPanel center = new JPanel(new BorderLayout(0, 8));
        center.setOpaque(false);
        JPanel infoPanel = new JPanel(new BorderLayout(0, 4));
        infoPanel.setOpaque(false);
        toolLabel.setText("Dump tool: " + status.dumpTool() + "    Restore tool: " + status.restoreTool()
                + (status.note().isBlank() ? "" : "    (" + status.note() + ")"));
        toolLabel.setForeground(status.supported() && status.dumpAvailable() && status.restoreAvailable()
                ? DbTheme.textMuted() : DbTheme.warning());
        infoPanel.add(toolLabel, BorderLayout.NORTH);
        JPanel fileRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        fileRow.setOpaque(false);
        fileRow.add(DbUi.mutedLabel("File"));
        DbUi.styleField(fileField, "dump file path");
        fileRow.add(fileField);
        browseButton = DbUi.smallButton("Choose…", DbIcons.Kind.FILE, "Choose dump file", this::chooseFile);
        fileRow.add(browseButton);
        infoPanel.add(fileRow, BorderLayout.CENTER);
        center.add(infoPanel, BorderLayout.NORTH);

        logArea.setEditable(false);
        DbUi.styleArea(logArea, true);
        JScrollPane logScroll = new JScrollPane(logArea);
        logScroll.setBorder(BorderFactory.createLineBorder(DbTheme.border()));
        logScroll.setPreferredSize(new Dimension(680, 190));
        center.add(logScroll, BorderLayout.CENTER);
        content.add(center, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        footer.add(stateLabel, BorderLayout.WEST);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.setOpaque(false);
        dumpButton = DbUi.button("Dump…", DbIcons.Kind.EXPORT, "Export database dump to file", this::runDump);
        restoreButton = DbUi.button("Restore…", DbIcons.Kind.OPEN,
                "Restore database from dump file", this::runRestore);
        dumpButton.setEnabled(status.supported() && status.dumpAvailable());
        restoreButton.setEnabled(status.supported() && status.restoreAvailable());
        buttons.add(dumpButton);
        buttons.add(restoreButton);
        buttons.add(DbUi.button("Close", null, null, this::dispose));
        footer.add(buttons, BorderLayout.EAST);
        content.add(footer, BorderLayout.SOUTH);

        setContentPane(content);
        setSize(740, 400);
        setMinimumSize(new Dimension(580, 320));
        setLocationRelativeTo(owner);
        DbUi.enableEscapeClose(this);
    }

    private void chooseFile() {
        JFileChooser chooser = new JFileChooser();
        chooser.setFileFilter(new FileNameExtensionFilter("SQL dump files (*.sql, *.dump)", "sql", "dump", "ddl", "txt"));
        if (fileField.getText() != null && !fileField.getText().isBlank()) {
            chooser.setSelectedFile(new File(fileField.getText().trim()));
        }
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            fileField.setText(chooser.getSelectedFile().getAbsolutePath());
        }
    }

    private Path targetFromField(boolean forSave) {
        String text = fileField.getText() == null ? "" : fileField.getText().trim();
        if (text.isEmpty()) {
            LocalDateTime now = LocalDateTime.now();
            String base = session == null || session.info().name() == null ? "database"
                    : session.info().name().replaceAll("[^A-Za-z0-9._-]+", "_");
            text = new File(System.getProperty("user.home"), base + "-" + now.format(TS) + ".sql").getAbsolutePath();
            fileField.setText(text);
        }
        if (forSave) {
            JFileChooser chooser = new JFileChooser();
            chooser.setFileFilter(new FileNameExtensionFilter("SQL dump files (*.sql, *.dump)", "sql", "dump", "txt"));
            chooser.setSelectedFile(new File(text));
            if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
                return null;
            }
            return chooser.getSelectedFile().toPath();
        }
        Path p = Path.of(text);
        if (!java.nio.file.Files.isRegularFile(p)) {
            stateLabel.setForeground(DbTheme.danger());
            stateLabel.setText("File not found: " + text);
            JFileChooser chooser = new JFileChooser();
            chooser.setFileFilter(new FileNameExtensionFilter("SQL dump files (*.sql, *.dump)", "sql", "dump", "txt"));
            if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
                return null;
            }
            return chooser.getSelectedFile().toPath();
        }
        return p;
    }

    private void runDump() {
        if (session == null) {
            return;
        }
        Path target = targetFromField(true);
        if (target == null) {
            return;
        }
        fileField.setText(target.toString());
        setBusy(true, "Dumping to " + target + "…");
        new SwingWorker<String, Void>() {
            @Override
            protected String doInBackground() throws Exception {
                return NativeDbTools.dump(session, target);
            }

            @Override
            protected void done() {
                setBusy(false, "");
                try {
                    String message = get();
                    logArea.append(message + "\n");
                    stateLabel.setForeground(DbTheme.success());
                    stateLabel.setText("Dump completed");
                } catch (Exception e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    logArea.append("ERROR: " + cause.getMessage() + "\n");
                    stateLabel.setForeground(DbTheme.danger());
                    stateLabel.setText("Dump failed");
                }
            }
        }.execute();
    }

    private void runRestore() {
        if (session == null) {
            return;
        }
        Path source = targetFromField(false);
        if (source == null) {
            return;
        }
        fileField.setText(source.toString());
        if (!DbUi.confirm(this, "Restore database",
                "Restore " + session.info().name() + " from " + source.getFileName() + "?\n"
                        + "Existing tables/objects in the dump may be overwritten.")) {
            return;
        }
        setBusy(true, "Restoring from " + source + "…");
        new SwingWorker<String, Void>() {
            @Override
            protected String doInBackground() throws Exception {
                return NativeDbTools.restore(session, source);
            }

            @Override
            protected void done() {
                setBusy(false, "");
                try {
                    String message = get();
                    logArea.append(message + "\n");
                    stateLabel.setForeground(DbTheme.success());
                    stateLabel.setText("Restore completed");
                } catch (Exception e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    logArea.append("ERROR: " + cause.getMessage() + "\n");
                    stateLabel.setForeground(DbTheme.danger());
                    stateLabel.setText("Restore failed");
                }
            }
        }.execute();
    }

    private void setBusy(boolean busy, String state) {
        dumpButton.setEnabled(!busy && status.supported() && status.dumpAvailable());
        restoreButton.setEnabled(!busy && status.supported() && status.restoreAvailable());
        browseButton.setEnabled(!busy);
        fileField.setEnabled(!busy);
        if (busy) {
            stateLabel.setForeground(DbTheme.textMuted());
            stateLabel.setText(state);
        }
    }
}
