package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.config.DbConfig;
import net.thevpc.dbclient.core.plugin.DbPluginCatalog;
import net.thevpc.dbclient.desktop.DbClientKernel;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Window;
import java.util.List;

/** Shows loaded plugins, configured Maven coordinates and supports live reload. */
public final class PluginsDialog extends JDialog {
    private final DbClientKernel kernel;
    private final Runnable onReloaded;
    private final DefaultTableModel model = new DefaultTableModel(
            new Object[]{"Id", "Plugin", "Version", "Source", "Description"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final DefaultListModel<String> coordinatesModel = new DefaultListModel<>();
    private final JList<String> coordinatesList = new JList<>(coordinatesModel);
    private final DefaultListModel<String> disabledModel = new DefaultListModel<>();
    private final JList<String> disabledList = new JList<>(disabledModel);
    private final JTable pluginTable = new JTable(model);
    private final JTextArea warningsArea = new JTextArea();
    private final JTextField coordinateField = new JTextField(34);
    private final JComboBox<CatalogItem> catalogCombo = new JComboBox<>();
    private final JLabel statusLabel = DbUi.mutedLabel(" ");

    private record CatalogItem(DbPluginCatalog.Entry entry) {
        @Override
        public String toString() {
            String cat = entry.category() == null || entry.category().isBlank() ? "" : "  ·  " + entry.category();
            return entry.name() + cat + "  —  " + entry.coordinate();
        }
    }

    public PluginsDialog(Window owner, DbClientKernel kernel) {
        this(owner, kernel, null);
    }

    public PluginsDialog(Window owner, DbClientKernel kernel, Runnable onReloaded) {
        super(owner, DbI18n.tr("Plugins"), ModalityType.APPLICATION_MODAL);
        this.kernel = kernel;
        this.onReloaded = onReloaded;
        setLayout(new BorderLayout());
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBorder(new EmptyBorder(16, 18, 14, 18));
        content.setBackground(DbTheme.surface());

        JPanel header = new JPanel(new BorderLayout(0, 4));
        header.setOpaque(false);
        JLabel title = new JLabel(DbI18n.tr("Plugins"));
        title.setFont(DbFonts.ui(Font.BOLD, 18f));
        title.setForeground(DbTheme.text());
        header.add(title, BorderLayout.NORTH);
        header.add(DbUi.mutedLabel("Discovered with Nuts NClassLoader + NServiceLoader from Maven coordinates. No plugin folder scan."), BorderLayout.CENTER);
        content.add(header, BorderLayout.NORTH);

        JPanel center = new JPanel(new BorderLayout(0, 8));
        center.setOpaque(false);
        JTable table = pluginTable;
        table.setRowHeight(26);
        table.setShowVerticalLines(false);
        table.setFillsViewportHeight(true);
        table.setFont(DbFonts.ui(Font.PLAIN, 12.5f));
        table.getTableHeader().setFont(DbFonts.ui(Font.BOLD, 11.5f));
        table.getColumnModel().getColumn(0).setPreferredWidth(170);
        table.getColumnModel().getColumn(1).setPreferredWidth(160);
        table.getColumnModel().getColumn(2).setPreferredWidth(70);
        table.getColumnModel().getColumn(3).setPreferredWidth(260);
        table.getColumnModel().getColumn(4).setPreferredWidth(360);
        JScrollPane tableScroll = new JScrollPane(table);
        center.add(tableScroll, BorderLayout.CENTER);

        JPanel lower = new JPanel(new BorderLayout(10, 0));
        lower.setOpaque(false);
        JPanel coordsPanel = new JPanel(new BorderLayout(0, 4));
        coordsPanel.setOpaque(false);
        coordsPanel.add(DbUi.sectionLabel("Configured external coordinates"), BorderLayout.NORTH);
        coordinatesList.setFont(DbFonts.mono(Font.PLAIN, 12f));
        coordinatesList.setVisibleRowCount(4);
        JScrollPane coordsScroll = new JScrollPane(coordinatesList);
        coordsScroll.setPreferredSize(new Dimension(380, 105));
        coordsPanel.add(coordsScroll, BorderLayout.CENTER);
        JPanel coordsButtons = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        coordsButtons.setOpaque(false);
        coordsButtons.add(DbUi.smallButton("Remove", DbIcons.Kind.DELETE, "Remove selected coordinate", this::removeCoordinate));
        coordsButtons.add(DbUi.smallButton("Disable", DbIcons.Kind.STOP, "Disable selected loaded plugin", this::disableSelected));
        coordsButtons.add(DbUi.smallButton("Enable", DbIcons.Kind.PLAY, "Enable selected disabled plugin", this::enableSelected));
        coordsButtons.add(DbUi.smallButton("Reload", DbIcons.Kind.REFRESH, "Reload plugins without restarting", this::reloadPlugins));
        coordsPanel.add(coordsButtons, BorderLayout.SOUTH);
        lower.add(coordsPanel, BorderLayout.WEST);

        JPanel warningsPanel = new JPanel(new BorderLayout(0, 4));
        warningsPanel.setOpaque(false);
        warningsPanel.add(DbUi.sectionLabel("Warnings / load messages"), BorderLayout.NORTH);
        warningsArea.setEditable(false);
        warningsArea.setLineWrap(true);
        warningsArea.setWrapStyleWord(true);
        warningsArea.setFont(DbFonts.mono(Font.PLAIN, 11.5f));
        warningsArea.setForeground(DbTheme.warning());
        warningsArea.setBackground(DbTheme.surfaceSunken());
        warningsArea.setBorder(new EmptyBorder(6, 8, 6, 8));
        JScrollPane warnScroll = new JScrollPane(warningsArea);
        warnScroll.setPreferredSize(new Dimension(420, 105));
        warningsPanel.add(warnScroll, BorderLayout.CENTER);
        JPanel rightCol = new JPanel(new BorderLayout(0, 6));
        rightCol.setOpaque(false);
        rightCol.add(warningsPanel, BorderLayout.CENTER);
        JPanel disabledPanel = new JPanel(new BorderLayout(0, 4));
        disabledPanel.setOpaque(false);
        disabledPanel.add(DbUi.sectionLabel("Disabled plugins"), BorderLayout.NORTH);
        disabledList.setFont(DbFonts.mono(Font.PLAIN, 12f));
        disabledList.setVisibleRowCount(3);
        JScrollPane disabledScroll = new JScrollPane(disabledList);
        disabledScroll.setPreferredSize(new Dimension(420, 72));
        disabledPanel.add(disabledScroll, BorderLayout.CENTER);
        rightCol.add(disabledPanel, BorderLayout.SOUTH);
        lower.add(rightCol, BorderLayout.CENTER);
        center.add(lower, BorderLayout.SOUTH);
        content.add(center, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout(8, 6));
        footer.setOpaque(false);
        JPanel addRow = new JPanel(new BorderLayout(6, 0));
        addRow.setOpaque(false);
        addRow.add(DbUi.mutedLabel("Add coordinate"), BorderLayout.WEST);
        DbUi.styleField(coordinateField, "group:artifact:version");
        addRow.add(coordinateField, BorderLayout.CENTER);
        addRow.add(DbUi.smallButton("Add", DbIcons.Kind.PLUS, "Save coordinate and reload", this::addCoordinate), BorderLayout.EAST);
        coordinateField.addActionListener(e -> addCoordinate());
        JPanel addArea = new JPanel(new BorderLayout(0, 4));
        addArea.setOpaque(false);
        JPanel catalogRow = new JPanel(new BorderLayout(6, 0));
        catalogRow.setOpaque(false);
        catalogRow.add(DbUi.mutedLabel("Catalog"), BorderLayout.WEST);
        catalogCombo.setMaximumRowCount(14);
        catalogRow.add(catalogCombo, BorderLayout.CENTER);
        catalogRow.add(DbUi.smallButton("Install", DbIcons.Kind.PLUG, "Add catalog coordinate and reload", this::installFromCatalog), BorderLayout.EAST);
        addArea.add(catalogRow, BorderLayout.NORTH);
        addArea.add(addRow, BorderLayout.SOUTH);
        footer.add(addArea, BorderLayout.NORTH);
        JPanel bottom = new JPanel(new BorderLayout());
        bottom.setOpaque(false);
        bottom.add(statusLabel, BorderLayout.WEST);
        JButton close = DbUi.button("Close", null, null, this::dispose);
        bottom.add(close, BorderLayout.EAST);
        footer.add(bottom, BorderLayout.SOUTH);
        content.add(footer, BorderLayout.SOUTH);

        setContentPane(content);
        setSize(1000, 620);
        setMinimumSize(new Dimension(760, 480));
        setLocationRelativeTo(owner);
        DbUi.enableEscapeClose(this);
        loadCatalog();
        refreshModel();
    }

    private void loadCatalog() {
        catalogCombo.removeAllItems();
        for (DbPluginCatalog.Entry e : DbPluginCatalog.load(kernel.config().pluginCatalogSource())) {
            catalogCombo.addItem(new CatalogItem(e));
        }
        catalogCombo.setRenderer(new javax.swing.DefaultListCellRenderer() {
            @Override
            public java.awt.Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                                  boolean isSelected, boolean cellHasFocus) {
                java.awt.Component c = super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof CatalogItem item) {
                    setToolTipText(item.entry().description());
                }
                return c;
            }
        });
    }

    private void installFromCatalog() {
        CatalogItem item = (CatalogItem) catalogCombo.getSelectedItem();
        if (item == null) {
            statusLabel.setForeground(DbTheme.warning());
            statusLabel.setText("Select a catalog entry");
            return;
        }
        String coordinate = item.entry().coordinate();
        kernel.config().addPluginCoordinate(coordinate);
        reloadPlugins();
        statusLabel.setForeground(DbTheme.success());
        statusLabel.setText("Installed '" + item.entry().name() + "' from catalog (" + coordinate + ")");
    }

    private void refreshModel() {
        model.setRowCount(0);
        for (DbClientKernel.PluginInfo p : kernel.plugins()) {
            model.addRow(new Object[]{p.id(), p.name(), p.version(), p.source(), p.description()});
        }
        coordinatesModel.clear();
        for (String c : kernel.config().pluginCoordinates()) {
            coordinatesModel.addElement(c);
        }
        disabledModel.clear();
        for (String id : kernel.config().disabledPlugins()) {
            disabledModel.addElement(id);
        }
        List<String> warnings = kernel.warnings();
        warningsArea.setText(warnings.isEmpty() ? "" : String.join("\n", warnings));
        warningsArea.setForeground(warnings.isEmpty() ? DbTheme.textMuted() : DbTheme.warning());
        if (warnings.isEmpty()) {
            warningsArea.setText("No warnings.");
        }
    }

    private void addCoordinate() {
        String c = coordinateField.getText().trim();
        if (c.isEmpty()) {
            statusLabel.setForeground(DbTheme.warning());
            statusLabel.setText("Enter a Maven coordinate, e.g. net.thevpc.dbclient.examples:dbclient-plugin-hello:1.0.0");
            return;
        }
        DbConfig config = kernel.config();
        config.addPluginCoordinate(c);
        coordinateField.setText("");
        reloadPlugins();
        if (statusLabel.getText() == null || !statusLabel.getText().startsWith("Reloaded")) {
            statusLabel.setForeground(DbTheme.success());
            statusLabel.setText("Saved '" + c + "'. Click Reload Plugins to apply.");
        }
    }

    private void removeCoordinate() {
        String selected = coordinatesList.getSelectedValue();
        if (selected == null) {
            statusLabel.setForeground(DbTheme.warning());
            statusLabel.setText("Select a coordinate to remove");
            return;
        }
        kernel.config().removePluginCoordinate(selected);
        reloadPlugins();
        statusLabel.setForeground(DbTheme.success());
        statusLabel.setText("Removed '" + selected + "'");
    }

    private void disableSelected() {
        int row = pluginTable.getSelectedRow();
        if (row < 0) {
            statusLabel.setForeground(DbTheme.warning());
            statusLabel.setText("Select a loaded plugin to disable");
            return;
        }
        String id = String.valueOf(model.getValueAt(row, 0));
        if ("dbclient.core".equals(id)) {
            statusLabel.setForeground(DbTheme.warning());
            statusLabel.setText("dbclient.core cannot be disabled");
            return;
        }
        kernel.config().addDisabledPlugin(id);
        reloadPlugins();
        statusLabel.setForeground(DbTheme.success());
        statusLabel.setText("Disabled '" + id + "'");
    }

    private void enableSelected() {
        String id = disabledList.getSelectedValue();
        if (id == null) {
            statusLabel.setForeground(DbTheme.warning());
            statusLabel.setText("Select a disabled plugin to enable");
            return;
        }
        kernel.config().removeDisabledPlugin(id);
        reloadPlugins();
        statusLabel.setForeground(DbTheme.success());
        statusLabel.setText("Enabled '" + id + "'");
    }

    private void reloadPlugins() {
        int before = kernel.pluginCount();
        try {
            kernel.reload();
            refreshModel();
            if (onReloaded != null) {
                onReloaded.run();
            }
            statusLabel.setForeground(DbTheme.success());
            statusLabel.setText("Reloaded " + kernel.pluginCount() + " plugin(s) (was " + before + ")");
        } catch (Throwable e) {
            statusLabel.setForeground(DbTheme.danger());
            statusLabel.setText("Reload failed: " + e.getMessage());
        }
    }
}
