package net.thevpc.dbclient.desktop.ui;

import org.h2.tools.Server;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;

/** Starts/stops embedded H2 TCP and web servers for sharing a database over the network. */
public final class ServerManagerDialog extends JDialog {
    private final JSpinner tcpPort = new JSpinner(new SpinnerNumberModel(9092, 1, 65535, 1));
    private final JSpinner webPort = new JSpinner(new SpinnerNumberModel(8082, 1, 65535, 1));
    private final JCheckBox allowOthers = new JCheckBox("Allow remote connections (-tcpAllowOthers)");
    private final JLabel tcpStatus = DbUi.mutedLabel("Stopped");
    private final JLabel webStatus = DbUi.mutedLabel("Stopped");
    private final JButton startTcp = DbUi.button("Start TCP Server", DbIcons.Kind.PLAY, "Start H2 TCP server", this::startTcp);
    private final JButton stopTcp = DbUi.button("Stop", DbIcons.Kind.STOP, "Stop H2 TCP server", this::stopTcp);
    private final JButton startWeb = DbUi.button("Start Web Console", DbIcons.Kind.PLAY, "Start H2 web console", this::startWeb);
    private final JButton stopWeb = DbUi.button("Stop", DbIcons.Kind.STOP, "Stop H2 web console", this::stopWeb);
    private Server tcpServer;
    private Server webServer;

    public ServerManagerDialog(Window owner) {
        super(owner, "Server Manager", ModalityType.MODELESS);
        setLayout(new BorderLayout());
        JPanel content = new JPanel(new BorderLayout(0, 12));
        content.setBorder(new EmptyBorder(16, 18, 14, 18));
        content.setBackground(DbTheme.surface());

        JPanel header = new JPanel(new BorderLayout(0, 4));
        header.setOpaque(false);
        JLabel title = new JLabel("Embedded Server Manager");
        title.setFont(DbFonts.ui(Font.BOLD, 18f));
        title.setForeground(DbTheme.text());
        header.add(title, BorderLayout.NORTH);
        header.add(DbUi.mutedLabel("Expose H2 databases over TCP or browse them through the H2 web console."), BorderLayout.CENTER);
        content.add(header, BorderLayout.NORTH);

        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(8, 0, 8, 10);
        gc.anchor = GridBagConstraints.WEST;
        addRow(form, gc, 0, "TCP port", tcpPort, tcpStatus, startTcp, stopTcp);
        addRow(form, gc, 1, "Web port", webPort, webStatus, startWeb, stopWeb);
        gc.gridx = 0;
        gc.gridy = 2;
        gc.gridwidth = 5;
        gc.fill = GridBagConstraints.HORIZONTAL;
        allowOthers.setOpaque(false);
        allowOthers.setForeground(DbTheme.text());
        form.add(allowOthers, gc);
        content.add(form, BorderLayout.CENTER);

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        footer.setOpaque(false);
        footer.add(DbUi.button("Close", null, null, this::dispose));
        content.add(footer, BorderLayout.SOUTH);

        setContentPane(content);
        stopTcp.setEnabled(false);
        stopWeb.setEnabled(false);
        pack();
        setMinimumSize(new java.awt.Dimension(640, 300));
        setLocationRelativeTo(owner);
    }

    private static void addRow(JPanel form, GridBagConstraints gc, int row, String label,
                               JSpinner port, JLabel status, JButton start, JButton stop) {
        gc.gridx = 0;
        gc.gridy = row;
        gc.gridwidth = 1;
        gc.fill = GridBagConstraints.NONE;
        form.add(DbUi.mutedLabel(label), gc);
        gc.gridx = 1;
        form.add(port, gc);
        gc.gridx = 2;
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.weightx = 1;
        form.add(status, gc);
        gc.weightx = 0;
        gc.fill = GridBagConstraints.NONE;
        gc.gridx = 3;
        form.add(start, gc);
        gc.gridx = 4;
        form.add(stop, gc);
    }

    private void startTcp() {
        try {
            if (tcpServer != null) {
                return;
            }
            int port = (Integer) tcpPort.getValue();
            java.util.List<String> args = new java.util.ArrayList<>();
            args.add("-tcpPort");
            args.add(Integer.toString(port));
            if (allowOthers.isSelected()) {
                args.add("-tcpAllowOthers");
            }
            tcpServer = Server.createTcpServer(args.toArray(String[]::new)).start();
            tcpStatus.setForeground(DbTheme.success());
            tcpStatus.setText("Running on port " + port);
            startTcp.setEnabled(false);
            stopTcp.setEnabled(true);
        } catch (Exception e) {
            tcpStatus.setForeground(DbTheme.danger());
            tcpStatus.setText("Failed: " + e.getMessage());
        }
    }

    private void stopTcp() {
        if (tcpServer != null) {
            try {
                tcpServer.stop();
            } catch (Exception ignored) {
            }
            tcpServer = null;
        }
        tcpStatus.setForeground(DbTheme.textMuted());
        tcpStatus.setText("Stopped");
        startTcp.setEnabled(true);
        stopTcp.setEnabled(false);
    }

    private void startWeb() {
        try {
            if (webServer != null) {
                return;
            }
            int port = (Integer) webPort.getValue();
            webServer = Server.createWebServer("-webPort", Integer.toString(port)).start();
            webStatus.setForeground(DbTheme.success());
            webStatus.setText("Running on port " + port);
            startWeb.setEnabled(false);
            stopWeb.setEnabled(true);
        } catch (Exception e) {
            webStatus.setForeground(DbTheme.danger());
            webStatus.setText("Failed: " + e.getMessage());
        }
    }

    private void stopWeb() {
        if (webServer != null) {
            try {
                webServer.stop();
            } catch (Exception ignored) {
            }
            webServer = null;
        }
        webStatus.setForeground(DbTheme.textMuted());
        webStatus.setText("Stopped");
        startWeb.setEnabled(true);
        stopWeb.setEnabled(false);
    }

    @Override
    public void dispose() {
        stopTcp();
        stopWeb();
        super.dispose();
    }
}
