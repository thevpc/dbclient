package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.model.DbConnectionInfo;
import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.core.session.TableColumn;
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
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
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
import java.util.LinkedHashMap;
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
    private final JComboBox<String> encodingCombo = new JComboBox<>(new String[]{
            "UTF-8", "ISO-8859-1", "windows-1252", "UTF-16", "UTF-16LE", "UTF-16BE"});
    private final JLabel mappingLabel = DbUi.mutedLabel("Automatic mapping");
    private final JLabel statusLabel = DbUi.mutedLabel(" ");
    private Map<Integer, String> columnMapping;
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
        importerCombo.addActionListener(e -> {
            updateImporterOptions();
            clearMapping();
        });
        addRow(form, gc, row++, "Format", importerCombo);
        addRow(form, gc, row++, "Table", tableCombo);

        JPanel filePanel = new JPanel(new BorderLayout(6, 0));
        filePanel.setOpaque(false);
        filePanel.add(fileField, BorderLayout.CENTER);
        JPanel fileButtons = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        fileButtons.setOpaque(false);
        fileButtons.add(DbUi.button("Browse…", DbIcons.Kind.OPEN, null, this::chooseFile));
        fileButtons.add(DbUi.smallButton("From Clipboard", DbIcons.Kind.COPY,
                "Load text from the system clipboard as the import file", this::loadFromClipboard));
        filePanel.add(fileButtons, BorderLayout.EAST);
        addRow(form, gc, row++, "File", filePanel);

        csvOptions = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        csvOptions.setOpaque(false);
        csvOptions.add(delimiterCombo);
        delimiterCombo.setPreferredSize(new Dimension(150, 28));
        csvOptions.add(DbUi.mutedLabel("Encoding"));
        encodingCombo.setPreferredSize(new Dimension(130, 28));
        csvOptions.add(encodingCombo);
        csvOptions.add(emptyAsNullCheck);
        emptyAsNullCheck.setOpaque(false);
        emptyAsNullCheck.setForeground(DbTheme.text());
        addRow(form, gc, row++, "Format options", csvOptions);

        JPanel checks = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 0));
        checks.setOpaque(false);
        headerCheck.setOpaque(false);
        headerCheck.setForeground(DbTheme.text());
        checks.add(headerCheck);
        addRow(form, gc, row++, "Header", checks);

        JPanel mappingRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        mappingRow.setOpaque(false);
        mappingRow.add(DbUi.smallButton("Preview & Map…", DbIcons.Kind.TABLE, "Preview the file and map source columns", this::previewAndMap));
        mappingRow.add(mappingLabel);
        addRow(form, gc, row++, "Column mapping", mappingRow);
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
        setSize(760, 480);
        setLocationRelativeTo(owner);
        DbUi.enableEscapeClose(this);
        updateImporterOptions();
        if (connectionCombo.getSelectedItem() != null) {
            loadTables();
        }
        fileField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                clearMapping();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                clearMapping();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                clearMapping();
            }
        });
        headerCheck.addItemListener(e -> clearMapping());
        tableCombo.addActionListener(e -> clearMapping());
    }

    private void clearMapping() {
        columnMapping = null;
        if (mappingLabel != null) {
            mappingLabel.setForeground(DbTheme.textMuted());
            mappingLabel.setText(DbI18n.tr("Automatic mapping"));
        }
    }

    private char selectedDelimiter() {
        return switch (delimiterCombo.getSelectedIndex()) {
            case 1 -> ';';
            case 2 -> '\t';
            case 3 -> '|';
            default -> ',';
        };
    }

    private Map<String, Object> importOptions(boolean includeMapping) {
        Map<String, Object> options = new HashMap<>();
        options.put("delimiter", selectedDelimiter());
        options.put("emptyAsNull", emptyAsNullCheck.isSelected());
        Object enc = encodingCombo.getSelectedItem();
        options.put("encoding", enc == null ? "UTF-8" : enc.toString());
        if (includeMapping && columnMapping != null && !columnMapping.isEmpty()) {
            options.put("columnMapping", new LinkedHashMap<>(columnMapping));
        }
        return options;
    }

    private void previewAndMap() {
        DbConnectionInfo info = (DbConnectionInfo) connectionCombo.getSelectedItem();
        TableInfo table = (TableInfo) tableCombo.getSelectedItem();
        DbTableImporter importer = (DbTableImporter) importerCombo.getSelectedItem();
        String pathText = fileField.getText().trim();
        if (info == null || table == null || importer == null || pathText.isEmpty()) {
            status("Select a connection, table, format and file first", true);
            return;
        }
        Path file = Path.of(pathText);
        if (!Files.isRegularFile(file)) {
            status("File not found: " + pathText, true);
            return;
        }
        boolean header = headerCheck.isSelected();
        Map<String, Object> options = importOptions(false);
        status("Loading preview…", false);
        new SwingWorker<List<TableColumn>, Void>() {
            @Override
            protected List<TableColumn> doInBackground() {
                JdbcSession session = shell.ensureConnected(info.id());
                return session.columns(table.catalog(), table.schema(), table.name());
            }

            @Override
            protected void done() {
                try {
                    List<TableColumn> columns = get();
                    ImportPreviewDialog dialog = new ImportPreviewDialog(
                            javax.swing.SwingUtilities.getWindowAncestor(ImportDataDialog.this),
                            importer, file, header, options, columns);
                    Map<Integer, String> mapping = dialog.open();
                    if (mapping != null) {
                        columnMapping = mapping.isEmpty() ? null : new LinkedHashMap<>(mapping);
                        if (columnMapping == null) {
                            mappingLabel.setForeground(DbTheme.textMuted());
                            mappingLabel.setText(DbI18n.tr("Automatic mapping"));
                        } else {
                            mappingLabel.setForeground(DbTheme.accent());
                            mappingLabel.setText(DbI18n.tr("Custom mapping") + " (" + columnMapping.size() + ")");
                        }
                        status("Column mapping ready", false);
                    } else {
                        status(" ", false);
                    }
                } catch (Exception e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    status("Preview failed: " + (cause.getMessage() == null ? cause.toString() : cause.getMessage()), true);
                }
            }
        }.execute();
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

    private void loadFromClipboard() {
        try {
            Object data = Toolkit.getDefaultToolkit().getSystemClipboard().getData(DataFlavor.stringFlavor);
            String text = data == null ? "" : data.toString();
            if (text.isBlank()) {
                status(DbI18n.tr("Clipboard is empty"), true);
                return;
            }
            DbTableImporter imp = (DbTableImporter) importerCombo.getSelectedItem();
            String ext = imp == null ? "csv" : imp.fileExtension();
            Charset cs = StandardCharsets.UTF_8;
            Object enc = encodingCombo.getSelectedItem();
            if (enc != null && !enc.toString().isBlank()) {
                try {
                    cs = Charset.forName(enc.toString());
                } catch (RuntimeException ignored) {
                }
            }
            Path tmp = Files.createTempFile("dbclient-clipboard-", "." + ext);
            Files.writeString(tmp, text, cs);
            tmp.toFile().deleteOnExit();
            fileField.setText(tmp.toAbsolutePath().toString());
            status(DbI18n.tr("Clipboard loaded") + " (" + text.length() + ")", false);
        } catch (Exception e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            status(DbI18n.tr("Clipboard load failed: ") + (cause.getMessage() == null ? cause.toString() : cause.getMessage()), true);
        }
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
        boolean header = headerCheck.isSelected();
        Map<String, Object> options = importOptions(true);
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
