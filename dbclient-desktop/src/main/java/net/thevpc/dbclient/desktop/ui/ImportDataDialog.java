package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.model.DbConnectionInfo;
import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.core.session.TableInfo;
import net.thevpc.dbclient.core.spi.DbTableImporter;
import net.thevpc.dbclient.desktop.DbClientKernel;
import net.thevpc.dbclient.desktop.api.DbShell;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import javax.swing.border.EmptyBorder;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Imports CSV/text or plugin-provided formats (e.g. Excel) into an existing table. */
public final class ImportDataDialog extends JDialog {
    private final DbClientKernel kernel;
    private final DbShell shell;
    private final JComboBox<DbConnectionInfo> connectionCombo = new JComboBox<>();
    private final JComboBox<TableInfo> tableCombo = new JComboBox<>();
    private final JComboBox<DbTableImporter> importerCombo = new JComboBox<>();
    private final JTextField fileField = new JTextField(32);
    private final JCheckBox headerCheck = new JCheckBox(DbI18n.tr("First row contains column names"), true);
    private final JCheckBox emptyAsNullCheck = new JCheckBox(DbI18n.tr("Treat empty values as NULL"), true);
    private final JComboBox<String> delimiterCombo = new JComboBox<>(new String[]{"Comma (,)", "Semicolon (;)", "Tab", "Pipe (|)"});
    private final JLabel statusLabel = DbUi.mutedLabel(" ");
    private final JButton importButton = DbUi.accent(DbUi.button("Import", DbIcons.Kind.EXPORT, "Import rows", this::startImport));
    private JPanel csvOptions;

    public ImportDataDialog(Window owner, DbShell shell, DbClientKernel kernel, String selectedConnectionId) {
        super(owner, DbI18n.tr("Import Data"), ModalityType.APPLICATION_MODAL);
        this.shell = shell;
        this.kernel = kernel;
        setLayout(new BorderLayout());
        JPanel content = new JPanel(new BorderLayout(0, 12));
        content.setBorder(new EmptyBorder(16, 18, 14, 18));
        content.setBackground(DbTheme.surface());

        JPanel header = new JPanel(new BorderLayout(0, 4));
        header.setOpaque(false);
        JLabel title = new JLabel(DbI18n.tr("Import data into a table"));
        title.setFont(DbFonts.ui(Font.BOLD, 18f));
        title.setForeground(DbTheme.text());
        header.add(title, BorderLayout.NORTH);
        header.add(DbUi.mutedLabel("Importers are extension points: CSV is built-in, Excel and others come from plugins."), BorderLayout.CENTER);
        content.add(header, BorderLayout.NORTH);

        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(6, 0, 6, 10);
        gc.anchor = GridBagConstraints.WEST;
        int row = 0;
        for (DbConnectionInfo c : kernel.config().connections()) {
            connectionCombo.addItem(c);
        }
        if (selectedConnectionId != null) {
            for (int i = 0; i < connectionCombo.getItemCount(); i++) {
                if (connectionCombo.getItemAt(i).id().equals(selectedConnectionId)) {
                    connectionCombo.setSelectedIndex(i);
                    break;
                }
            }
        }
        connectionCombo.addActionListener(e -> loadTables());
        addRow(form, gc, row++, "Connection", connectionCombo);

        for (DbTableImporter imp : kernel.registry().extensions(DbTableImporter.class)) {
            importerCombo.addItem(imp);
        }
        importerCombo.setRenderer(new javax.swing.DefaultListCellRenderer() {
            @Override
            public java.awt.Component getListCellRendererComponent(javax.swing.JList<?> list, Object value, int index,
                                                                  boolean isSelected, boolean cellHasFocus) {
                Object text = value instanceof DbTableImporter imp
                        ? imp.label() + " (*." + imp.fileExtension() + ")" : value;
                return super.getListCellRendererComponent(list, text, index, isSelected, cellHasFocus);
            }
        });
        importerCombo.addActionListener(e -> updateImporterOptions());
        addRow(form, gc, row++, "Format", importerCombo);
        addRow(form, gc, row++, "Table", tableCombo);

        JPanel filePanel = new JPanel(new BorderLayout(6, 0));
        filePanel.setOpaque(false);
        filePanel.add(fileField, BorderLayout.CENTER);
        filePanel.add(DbUi.button("Browse…", DbIcons.Kind.OPEN, null, this::chooseFile), BorderLayout.EAST);
        addRow(form, gc, row++, "File", filePanel);

        csvOptions = new JPanel(new GridBagLayout());
        csvOptions.setOpaque(false);
        GridBagConstraints cgc = new GridBagConstraints();
        cgc.insets = new Insets(4, 0, 4, 10);
        cgc.anchor = GridBagConstraints.WEST;
        cgc.gridx = 0;
        cgc.gridy = 0;
        csvOptions.add(delimiterCombo, cgc);
        delimiterCombo.setPreferredSize(new Dimension(150, 28));
        cgc.gridx = 1;
        csvOptions.add(emptyAsNullCheck, cgc);
        emptyAsNullCheck.setOpaque(false);
        emptyAsNullCheck.setForeground(DbTheme.text());
        addRow(form, gc, row++, "Format options", csvOptions);

        JPanel checks = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 0));
        checks.setOpaque(false);
        headerCheck.setOpaque(false);
        headerCheck.setForeground(DbTheme.text());
        checks.add(headerCheck);
        addRow(form, gc, row++, "Header", checks);
        content.add(form, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        footer.add(statusLabel, BorderLayout.WEST);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.setOpaque(false);
        JButton cancel = DbUi.button("Cancel", null, null, this::dispose);
        buttons.add(cancel);
        buttons.add(importButton);
        footer.add(buttons, BorderLayout.EAST);
        content.add(footer, BorderLayout.SOUTH);

        setContentPane(content);
        getRootPane().setDefaultButton(importButton);
        setSize(680, 420);
        setLocationRelativeTo(owner);
        DbUi.enableEscapeClose(this);
        updateImporterOptions();
        if (connectionCombo.getSelectedItem() != null) {
            loadTables();
        }
    }

    private void updateImporterOptions() {
        DbTableImporter imp = (DbTableImporter) importerCombo.getSelectedItem();
        boolean csv = imp == null || "csv".equals(imp.id());
        if (csvOptions != null) {
            csvOptions.setVisible(csv);
        }
        revalidate();
        repaint();
    }

    private static void addRow(JPanel form, GridBagConstraints gc, int row, String label, java.awt.Component field) {
        gc.gridx = 0;
        gc.gridy = row;
        gc.weightx = 0;
        gc.fill = GridBagConstraints.NONE;
        form.add(DbUi.mutedLabel(label), gc);
        gc.gridx = 1;
        gc.weightx = 1;
        gc.fill = GridBagConstraints.HORIZONTAL;
        form.add(field, gc);
    }

    private void chooseFile() {
        DbTableImporter imp = (DbTableImporter) importerCombo.getSelectedItem();
        JFileChooser chooser = new JFileChooser(kernel.config().lastDirectory());
        if (imp != null) {
            List<String> exts = imp.fileExtensions();
            chooser.setFileFilter(new FileNameExtensionFilter(imp.label(), exts.toArray(String[]::new)));
        }
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            fileField.setText(chooser.getSelectedFile().getAbsolutePath());
            kernel.config().lastDirectory(chooser.getSelectedFile().getParent());
        }
    }

    private void loadTables() {
        DbConnectionInfo info = (DbConnectionInfo) connectionCombo.getSelectedItem();
        tableCombo.removeAllItems();
        if (info == null) {
            return;
        }
        statusLabel.setForeground(DbTheme.textMuted());
        statusLabel.setText("Loading tables…");
        new SwingWorker<JdbcSession, Void>() {
            @Override
            protected JdbcSession doInBackground() {
                return shell.ensureConnected(info.id());
            }

            @Override
            protected void done() {
                try {
                    JdbcSession session = get();
                    int count = 0;
                    for (TableInfo t : session.tables()) {
                        tableCombo.addItem(t);
                        count++;
                    }
                    statusLabel.setText(count + " table(s) available");
                    shell.refreshConnections();
                } catch (Exception e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    statusLabel.setForeground(DbTheme.danger());
                    statusLabel.setText("Cannot connect: " + cause.getMessage());
                }
            }
        }.execute();
    }

    private void startImport() {
        DbConnectionInfo info = (DbConnectionInfo) connectionCombo.getSelectedItem();
        TableInfo table = (TableInfo) tableCombo.getSelectedItem();
        DbTableImporter importer = (DbTableImporter) importerCombo.getSelectedItem();
        String pathText = fileField.getText().trim();
        if (info == null) {
            status("Select a connection", true);
            return;
        }
        if (importer == null) {
            status("No import format available", true);
            return;
        }
        if (table == null) {
            status("Select a target table", true);
            return;
        }
        if (pathText.isEmpty()) {
            status("Select a file", true);
            return;
        }
        Path file = Path.of(pathText);
        if (!Files.isRegularFile(file)) {
            status("File not found: " + pathText, true);
            return;
        }
        char delimiter = switch (delimiterCombo.getSelectedIndex()) {
            case 1 -> ';';
            case 2 -> '\t';
            case 3 -> '|';
            default -> ',';
        };
        boolean header = headerCheck.isSelected();
        Map<String, Object> options = new HashMap<>();
        options.put("delimiter", delimiter);
        options.put("emptyAsNull", emptyAsNullCheck.isSelected());
        importButton.setEnabled(false);
        status("Importing…", false);
        new SwingWorker<Integer, Void>() {
            @Override
            protected Integer doInBackground() throws Exception {
                JdbcSession session = shell.ensureConnected(info.id());
                return importer.importFile(session, table.qualifiedName(), file, header, options);
            }

            @Override
            protected void done() {
                importButton.setEnabled(true);
                try {
                    int count = get();
                    status("Imported " + count + " row(s) into " + table.qualifiedName(), false);
                    statusLabel.setForeground(DbTheme.success());
                    shell.status("Imported " + count + " row(s) into " + table.qualifiedName());
                    shell.refreshConnections();
                } catch (Exception e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    status("Import failed: " + (cause.getMessage() == null ? cause.toString() : cause.getMessage()), true);
                }
            }
        }.execute();
    }

    private void status(String msg, boolean error) {
        statusLabel.setForeground(error ? DbTheme.danger() : DbTheme.textMuted());
        statusLabel.setText(msg);
    }
}
