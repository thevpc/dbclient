package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.config.DbConfig;
import net.thevpc.dbclient.core.model.DbConnectionInfo;
import net.thevpc.dbclient.core.spi.DbDriverManager;
import net.thevpc.dbclient.core.spi.DbDriverProvider;
import net.thevpc.dbclient.desktop.DbClientKernel;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.util.List;

/** Modern modal editor for a saved JDBC connection. */
public final class ConnectionDialog extends JDialog {
    public record Result(DbConnectionInfo info, boolean connectNow) {
    }

    private record DriverItem(DbDriverProvider provider) {
        @Override
        public String toString() {
            return provider.name() + (provider.category().equals("Embedded") ? "  ·  embedded" : "  ·  server");
        }
    }

    private final DbDriverManager driverManager;
    private final DbConnectionInfo original;
    private final List<DbDriverProvider> providers;
    private final JTextField nameField = new JTextField(28);
    private final JComboBox<DriverItem> driverCombo;
    private final JTextField urlField = new JTextField(34);
    private final JTextField userField = new JTextField(20);
    private final JPasswordField passwordField = new JPasswordField(20);
    private final JTextField hostField = new JTextField("localhost", 12);
    private final JTextField portField = new JTextField(5);
    private final JTextField databaseField = new JTextField(12);
    private JButton buildUrlButton;
    private final JCheckBox autoCommitCheck = new JCheckBox("Auto-commit", true);
    private final JCheckBox readOnlyCheck = new JCheckBox("Read-only");
    private final JLabel hintLabel = DbUi.mutedLabel("");
    private final JLabel testLabel = new JLabel(" ");
    private final JButton testButton = DbUi.button("Test", DbIcons.Kind.CHECK, "Test the connection", this::testConnection);
    private String lastSampleUrl;
    private Result result;

    public ConnectionDialog(Window owner, DbClientKernel kernel, DbConnectionInfo existing) {
        super(owner, existing == null ? "New Connection" : "Edit Connection", ModalityType.APPLICATION_MODAL);
        this.driverManager = kernel.driverManager();
        this.original = existing;
        this.providers = kernel.registry().extensions(DbDriverProvider.class);
        this.driverCombo = new JComboBox<>();
        for (DbDriverProvider p : providers) {
            driverCombo.addItem(new DriverItem(p));
        }
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setLayout(new BorderLayout());
        buildUi();
        populate(existing);
        pack();
        setMinimumSize(new Dimension(620, 420));
        setLocationRelativeTo(owner);
        DbTheme.addChangeListener(this::repaint);
    }

    private void buildUi() {
        JPanel content = new JPanel(new BorderLayout());
        content.setBorder(new EmptyBorder(18, 20, 14, 20));
        content.setBackground(DbTheme.surface());

        JPanel header = new JPanel(new BorderLayout(0, 4));
        header.setOpaque(false);
        JLabel title = new JLabel(original == null ? "Connect to a database" : "Edit connection");
        title.setFont(DbFonts.ui(Font.BOLD, 18f));
        title.setForeground(DbTheme.text());
        JLabel sub = DbUi.mutedLabel("Save once and reconnect any time. JDBC drivers are resolved by Nuts on demand.");
        header.add(title, BorderLayout.NORTH);
        header.add(sub, BorderLayout.CENTER);
        content.add(header, BorderLayout.NORTH);

        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        form.setBorder(new EmptyBorder(18, 0, 8, 0));
        GridBagConstraints gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = 0;
        gc.anchor = GridBagConstraints.WEST;
        gc.insets = new Insets(6, 0, 6, 12);
        gc.fill = GridBagConstraints.NONE;

        gc.gridx = 0; addRow(form, gc, 0, "Name", nameField);
        DbUi.styleField(nameField, "My database");
        driverCombo.setMaximumRowCount(14);
        addRow(form, gc, 1, "Driver", driverCombo);
        JPanel urlPanel = new JPanel(new BorderLayout(8, 2));
        urlPanel.setOpaque(false);
        urlPanel.add(urlField, BorderLayout.CENTER);
        JButton sampleButton = DbUi.smallButton("Sample", DbIcons.Kind.REFRESH, "Reset URL to the driver sample", this::resetToSample);
        urlPanel.add(sampleButton, BorderLayout.EAST);
        addRow(form, gc, 2, "JDBC URL", urlPanel);
        gc.gridx = 0; gc.gridy = 3; gc.gridwidth = 2;
        gc.insets = new Insets(0, 110, 4, 0);
        gc.fill = GridBagConstraints.HORIZONTAL;
        form.add(hintLabel, gc);
        gc.gridwidth = 1;
        gc.fill = GridBagConstraints.NONE;

        JPanel serverPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        serverPanel.setOpaque(false);
        serverPanel.add(DbUi.mutedLabel("Host"));
        serverPanel.add(hostField);
        serverPanel.add(DbUi.mutedLabel("Port"));
        serverPanel.add(portField);
        serverPanel.add(DbUi.mutedLabel("Database"));
        serverPanel.add(databaseField);
        buildUrlButton = DbUi.smallButton("Build URL", DbIcons.Kind.REFRESH, "Build JDBC URL from host/port/database", this::buildUrl);
        serverPanel.add(buildUrlButton);
        addRow(form, gc, 4, "Server", serverPanel);

        addRow(form, gc, 5, "User", userField);
        addRow(form, gc, 6, "Password", passwordField);
        DbUi.styleField(userField, "optional");

        JPanel options = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        options.setOpaque(false);
        autoCommitCheck.setOpaque(false);
        autoCommitCheck.setForeground(DbTheme.text());
        readOnlyCheck.setOpaque(false);
        readOnlyCheck.setForeground(DbTheme.text());
        options.add(autoCommitCheck);
        options.add(Box.createHorizontalStrut(18));
        options.add(readOnlyCheck);
        addRow(form, gc, 7, "Options", options);

        content.add(form, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout(10, 0));
        footer.setOpaque(false);
        footer.setBorder(new EmptyBorder(8, 0, 0, 0));
        testButton.setName("test");
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        left.setOpaque(false);
        left.add(testButton);
        left.add(testLabel);
        footer.add(left, BorderLayout.WEST);

        JButton cancel = DbUi.button("Cancel", null, null, this::dispose);
        JButton save = DbUi.button("Save", DbIcons.Kind.SAVE, "Save without connecting", () -> finish(false));
        JButton connect = DbUi.accent(DbUi.button("Save & Connect", DbIcons.Kind.CONNECT, "Save and open a session", () -> finish(true)));
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        right.setOpaque(false);
        right.add(cancel);
        right.add(save);
        right.add(connect);
        footer.add(right, BorderLayout.EAST);
        content.add(footer, BorderLayout.SOUTH);

        setContentPane(content);
        getRootPane().setDefaultButton(connect);

        driverCombo.addActionListener(e -> {
            DriverItem item = (DriverItem) driverCombo.getSelectedItem();
            if (item != null) {
                DbDriverProvider p = item.provider();
                String url = urlField.getText().trim();
                if (url.isEmpty() || url.equals(lastSampleUrl)) {
                    urlField.setText(p.sampleUrl());
                }
                lastSampleUrl = p.sampleUrl();
                hintLabel.setText("<html>Template: <code>" + escapeHtml(p.urlTemplate()) + "</code></html>");
                if (nameField.getText().isBlank()) {
                    nameField.setText(p.name());
                }
                boolean server = p.defaultPort() > 0;
                hostField.setEnabled(server);
                portField.setEnabled(server);
                databaseField.setEnabled(server);
                if (buildUrlButton != null) {
                    buildUrlButton.setEnabled(server);
                }
                if (server) {
                    portField.setText(Integer.toString(p.defaultPort()));
                    if (databaseField.getText().isBlank()) {
                        databaseField.setText("dbname");
                    }
                } else {
                    portField.setText("");
                }
            }
        });
    }

    private void buildUrl() {
        if (driverCombo.getSelectedItem() instanceof DriverItem item) {
            DbDriverProvider p = item.provider();
            if (p.defaultPort() <= 0) {
                return;
            }
            int port;
            try {
                port = Integer.parseInt(portField.getText().trim());
            } catch (NumberFormatException e) {
                port = p.defaultPort();
                portField.setText(Integer.toString(port));
            }
            urlField.setText(p.buildUrl(hostField.getText(), port, databaseField.getText()));
        }
    }

    private static void addRow(JPanel form, GridBagConstraints gc, int row, String label, Component field) {
        gc.gridx = 0;
        gc.gridy = row;
        gc.weightx = 0;
        gc.fill = GridBagConstraints.NONE;
        gc.insets = new Insets(6, 0, 6, 12);
        JLabel l = DbUi.mutedLabel(label);
        form.add(l, gc);
        gc.gridx = 1;
        gc.weightx = 1;
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.insets = new Insets(6, 0, 6, 0);
        form.add(field, gc);
    }

    private static String escapeHtml(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private void populate(DbConnectionInfo existing) {
        if (existing != null) {
            nameField.setText(existing.name());
            urlField.setText(existing.url());
            userField.setText(existing.user());
            passwordField.setText(existing.password());
            autoCommitCheck.setSelected(existing.autoCommit());
            readOnlyCheck.setSelected(existing.readOnly());
            boolean found = false;
            for (int i = 0; i < driverCombo.getItemCount(); i++) {
                if (driverCombo.getItemAt(i).provider().id().equals(existing.driverId())) {
                    driverCombo.setSelectedIndex(i);
                    found = true;
                    break;
                }
            }
            if (!found && driverCombo.getItemCount() > 0) {
                driverCombo.setSelectedIndex(0);
            }
            lastSampleUrl = urlField.getText().trim();
        } else if (driverCombo.getItemCount() > 0) {
            driverCombo.setSelectedIndex(0);
            DriverItem item = (DriverItem) driverCombo.getSelectedItem();
            if (item != null) {
                urlField.setText(item.provider().sampleUrl());
                nameField.setText(item.provider().name());
                lastSampleUrl = item.provider().sampleUrl();
            }
        }
        if (driverCombo.getSelectedItem() instanceof DriverItem item) {
            hintLabel.setText("<html>Template: <code>" + escapeHtml(item.provider().urlTemplate()) + "</code></html>");
        }
    }

    private void resetToSample() {
        if (driverCombo.getSelectedItem() instanceof DriverItem item) {
            urlField.setText(item.provider().sampleUrl());
        }
    }

    private DbConnectionInfo collect() {
        DriverItem item = (DriverItem) driverCombo.getSelectedItem();
        if (item == null) {
            throw new IllegalArgumentException("Select a JDBC driver");
        }
        String name = nameField.getText().trim();
        if (name.isEmpty()) {
            throw new IllegalArgumentException("Connection name is required");
        }
        String url = urlField.getText().trim();
        if (url.isEmpty()) {
            throw new IllegalArgumentException("JDBC URL is required");
        }
        String id = original == null ? DbConnectionInfo.newId() : original.id();
        String color = original == null ? "blue" : original.colorTag();
        return new DbConnectionInfo(id, name, item.provider().id(), url, userField.getText(),
                new String(passwordField.getPassword()), autoCommitCheck.isSelected(),
                readOnlyCheck.isSelected(), color);
    }

    private DbConnectionInfo collectValidated() {
        try {
            return collect();
        } catch (IllegalArgumentException e) {
            testLabel.setForeground(DbTheme.danger());
            testLabel.setText(e.getMessage());
            return null;
        }
    }

    private void testConnection() {
        DbConnectionInfo info = collectValidated();
        if (info == null) {
            return;
        }
        testButton.setEnabled(false);
        testLabel.setForeground(DbTheme.textMuted());
        testLabel.setText("Testing…");
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws Exception {
                driverManager.testConnection(info);
                return null;
            }

            @Override
            protected void done() {
                testButton.setEnabled(true);
                try {
                    get();
                    testLabel.setForeground(DbTheme.success());
                    testLabel.setText("Connected successfully");
                } catch (Exception e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    String msg = cause.getMessage() == null ? cause.toString() : cause.getMessage();
                    if (msg.length() > 70) {
                        msg = msg.substring(0, 67) + "...";
                    }
                    testLabel.setForeground(DbTheme.danger());
                    testLabel.setText("Failed: " + msg);
                    testLabel.setToolTipText(cause.toString());
                }
            }
        }.execute();
    }

    private void finish(boolean connectNow) {
        DbConnectionInfo info = collectValidated();
        if (info == null) {
            return;
        }
        DbConfig cfg = null;
        this.result = new Result(info, connectNow);
        dispose();
    }

    public Result openDialog() {
        setVisible(true);
        return result;
    }
}
