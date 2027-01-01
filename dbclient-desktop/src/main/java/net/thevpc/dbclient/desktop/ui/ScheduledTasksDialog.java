package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.config.DbConfig;
import net.thevpc.dbclient.core.model.DbConnectionInfo;
import net.thevpc.dbclient.desktop.DbClientKernel;
import net.thevpc.dbclient.desktop.ScheduledTaskService;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/** Manages recurring SQL tasks (connection, interval, enabled state) and shows run results. */
public final class ScheduledTasksDialog extends JDialog {
    private final DbClientKernel kernel;
    private final ScheduledTaskService service;
    private final DefaultListModel<String> listModel = new DefaultListModel<>();
    private final JList<String> taskList = new JList<>(listModel);
    private final JTextField nameField = new JTextField(22);
    private final JComboBox<DbConnectionInfo> connectionCombo = new JComboBox<>();
    private final JSpinner intervalSpinner = new JSpinner(new SpinnerNumberModel(60, 1, 86400, 1));
    private final JCheckBox enabledCheck = new JCheckBox(DbI18n.tr("Enabled"));
    private final JTextArea sqlArea = new JTextArea(8, 48);
    private final JLabel status = DbUi.mutedLabel(" ");
    private final JTextArea logArea = new JTextArea(6, 48);
    private final List<DbConfig.ScheduledTask> tasks = new ArrayList<>();
    private final List<Runnable> listeners = new ArrayList<>();
    private final Consumer<ScheduledTaskService.TaskRun> runListener;
    private String currentId;

    public ScheduledTasksDialog(Window owner, DbClientKernel kernel) {
        super(owner, DbI18n.tr("Scheduled Tasks"), ModalityType.MODELESS);
        this.kernel = kernel;
        this.service = kernel.scheduler();
        setLayout(new BorderLayout());
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBorder(new EmptyBorder(14, 16, 12, 16));
        content.setBackground(DbTheme.surface());
        JLabel title = new JLabel(DbI18n.tr("Scheduled Tasks"));
        title.setFont(DbFonts.ui(Font.BOLD, 17f));
        title.setForeground(DbTheme.text());
        content.add(title, BorderLayout.NORTH);

        JPanel center = new JPanel(new BorderLayout(12, 0));
        center.setOpaque(false);
        taskList.setFont(DbFonts.ui(Font.PLAIN, 12.5f));
        JScrollPane listScroll = new JScrollPane(taskList);
        listScroll.setBorder(BorderFactory.createLineBorder(DbTheme.border()));
        listScroll.setPreferredSize(new Dimension(210, 380));
        center.add(listScroll, BorderLayout.WEST);

        JPanel form = new JPanel(new BorderLayout(0, 6));
        form.setOpaque(false);
        JPanel fields = new JPanel(new GridBagLayout());
        fields.setOpaque(false);
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(3, 0, 3, 6);
        gc.anchor = GridBagConstraints.WEST;
        gc.gridx = 0;
        gc.gridy = 0;
        fields.add(DbUi.mutedLabel("Name"), gc);
        gc.gridx = 1;
        gc.weightx = 1;
        gc.fill = GridBagConstraints.HORIZONTAL;
        fields.add(nameField, gc);
        gc.gridx = 0;
        gc.gridy = 1;
        gc.weightx = 0;
        gc.fill = GridBagConstraints.NONE;
        fields.add(DbUi.mutedLabel("Connection"), gc);
        gc.gridx = 1;
        gc.fill = GridBagConstraints.HORIZONTAL;
        connectionCombo.setPreferredSize(new Dimension(260, 26));
        fields.add(connectionCombo, gc);
        gc.gridx = 0;
        gc.gridy = 2;
        gc.fill = GridBagConstraints.NONE;
        fields.add(DbUi.mutedLabel("Interval (seconds)"), gc);
        gc.gridx = 1;
        JPanel intervalRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        intervalRow.setOpaque(false);
        intervalRow.add(intervalSpinner);
        enabledCheck.setOpaque(false);
        enabledCheck.setForeground(DbTheme.text());
        intervalRow.add(enabledCheck);
        fields.add(intervalRow, gc);
        form.add(fields, BorderLayout.NORTH);

        DbUi.styleArea(sqlArea, true);
        sqlArea.setText("");
        JScrollPane sqlScroll = new JScrollPane(sqlArea);
        sqlScroll.setBorder(BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(DbTheme.border()), DbI18n.tr("SQL script")));
        form.add(sqlScroll, BorderLayout.CENTER);

        JPanel right = new JPanel(new BorderLayout(0, 8));
        right.setOpaque(false);
        right.add(form, BorderLayout.CENTER);
        logArea.setEditable(false);
        DbUi.styleArea(logArea, true);
        JScrollPane logScroll = new JScrollPane(logArea);
        logScroll.setBorder(BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(DbTheme.border()), DbI18n.tr("Run log")));
        logScroll.setPreferredSize(new Dimension(480, 130));
        right.add(logScroll, BorderLayout.SOUTH);
        center.add(right, BorderLayout.CENTER);
        content.add(center, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        footer.add(status, BorderLayout.WEST);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.setOpaque(false);
        buttons.add(DbUi.smallButton("New", DbIcons.Kind.PLUS, "Clear form for a new task", this::newTask));
        buttons.add(DbUi.smallButton("Save Task", DbIcons.Kind.SAVE, "Save current task and reschedule", this::saveTask));
        buttons.add(DbUi.smallButton("Remove", DbIcons.Kind.DELETE, "Remove selected task", this::removeTask));
        buttons.add(DbUi.smallButton("Run Now", DbIcons.Kind.PLAY, "Execute selected task now", this::runNow));
        buttons.add(DbUi.button("Close", null, null, this::dispose));
        footer.add(buttons, BorderLayout.EAST);
        content.add(footer, BorderLayout.SOUTH);

        setContentPane(content);
        enabledCheck.setSelected(true);
        for (DbConnectionInfo c : kernel.config().connections()) {
            connectionCombo.addItem(c);
        }
        connectionCombo.setRenderer(new javax.swing.DefaultListCellRenderer() {
            @Override
            public java.awt.Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                                  boolean isSelected, boolean cellHasFocus) {
                java.awt.Component c = super.getListCellRendererComponent(list,
                        value instanceof DbConnectionInfo info ? info.displayLabel() : value,
                        index, isSelected, cellHasFocus);
                if (value instanceof DbConnectionInfo info) {
                    setIcon(DbIcons.of(DbIcons.Kind.DATABASE, 13, DbUi.connectionColor(info.colorTag())));
                }
                return c;
            }
        });
        taskList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                loadSelected();
            }
        });
        this.runListener = run -> SwingUtilities.invokeLater(() -> {
            logArea.append(run.startedAt() + "  [" + (run.success() ? "OK" : "FAILED") + "]  "
                    + run.taskName() + "  (" + run.durationMs() + " ms): " + run.message() + "\n");
            if (run.taskId() != null && run.taskId().equals(currentId)) {
                status.setForeground(run.success() ? DbTheme.success() : DbTheme.danger());
                status.setText("Last run: " + (run.success() ? "OK" : "failed") + " — " + run.message());
            }
        });
        service.addListener(runListener);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent e) {
                service.removeListener(runListener);
            }
        });
        refreshList();
        setSize(940, 580);
        setMinimumSize(new Dimension(700, 440));
        setLocationRelativeTo(owner);
        DbUi.enableEscapeClose(this);
    }

    private void refreshList() {
        tasks.clear();
        tasks.addAll(kernel.config().scheduledTasks());
        listModel.clear();
        for (DbConfig.ScheduledTask t : tasks) {
            listModel.addElement(display(t));
        }
        if (!tasks.isEmpty()) {
            int idx = 0;
            if (currentId != null) {
                for (int i = 0; i < tasks.size(); i++) {
                    if (tasks.get(i).id().equals(currentId)) {
                        idx = i;
                        break;
                    }
                }
            }
            taskList.setSelectedIndex(idx);
            loadSelected();
        } else {
            newTask();
        }
    }

    private static String display(DbConfig.ScheduledTask t) {
        String every = t.intervalSeconds() >= 60
                ? (t.intervalSeconds() / 60) + "m" + (t.intervalSeconds() % 60 == 0 ? "" : " " + (t.intervalSeconds() % 60) + "s")
                : t.intervalSeconds() + "s";
        return t.name() + "  ·  " + every + (t.enabled() ? "" : "  ·  off");
    }

    private void loadSelected() {
        int idx = taskList.getSelectedIndex();
        if (idx < 0 || idx >= tasks.size()) {
            return;
        }
        DbConfig.ScheduledTask t = tasks.get(idx);
        currentId = t.id();
        nameField.setText(t.name());
        intervalSpinner.setValue(Math.max(1, t.intervalSeconds()));
        enabledCheck.setSelected(t.enabled());
        sqlArea.setText(t.sql());
        for (int i = 0; i < connectionCombo.getItemCount(); i++) {
            DbConnectionInfo c = connectionCombo.getItemAt(i);
            if (c.id().equals(t.connectionId())) {
                connectionCombo.setSelectedIndex(i);
                break;
            }
        }
        ScheduledTaskService.TaskRun run = service.lastRun(t.id());
        if (run != null) {
            status.setForeground(run.success() ? DbTheme.success() : DbTheme.danger());
            status.setText("Last run: " + (run.success() ? "OK" : "failed") + " — " + run.message());
        } else {
            status.setForeground(DbTheme.textMuted());
            status.setText(" ");
        }
    }

    private void newTask() {
        taskList.clearSelection();
        currentId = null;
        nameField.setText("");
        intervalSpinner.setValue(60);
        enabledCheck.setSelected(true);
        sqlArea.setText("");
        if (connectionCombo.getItemCount() > 0) {
            connectionCombo.setSelectedIndex(0);
        }
        status.setForeground(DbTheme.textMuted());
        status.setText("New task");
        nameField.requestFocusInWindow();
    }

    private DbConfig.ScheduledTask formTask() {
        String name = nameField.getText() == null ? "" : nameField.getText().trim();
        String sql = sqlArea.getText() == null ? "" : sqlArea.getText().trim();
        if (name.isEmpty() || sql.isEmpty()) {
            status.setForeground(DbTheme.danger());
            status.setText("Name and SQL are required");
            return null;
        }
        DbConnectionInfo conn = (DbConnectionInfo) connectionCombo.getSelectedItem();
        String id = currentId == null || currentId.isBlank() ? "task-" + UUID.randomUUID() : currentId;
        return new DbConfig.ScheduledTask(id, name, conn == null ? "" : conn.id(), sql,
                ((Number) intervalSpinner.getValue()).intValue(), enabledCheck.isSelected());
    }

    private void saveTask() {
        DbConfig.ScheduledTask task = formTask();
        if (task == null) {
            return;
        }
        currentId = task.id();
        kernel.config().saveScheduledTask(task);
        service.reload();
        refreshList();
        status.setForeground(DbTheme.success());
        status.setText("Saved task '" + task.name() + "'");
    }

    private void removeTask() {
        if (currentId == null) {
            return;
        }
        if (!DbUi.confirm(this, "Remove scheduled task", "Remove the selected scheduled task?")) {
            return;
        }
        kernel.config().removeScheduledTask(currentId);
        currentId = null;
        service.reload();
        refreshList();
        status.setForeground(DbTheme.success());
        status.setText("Task removed");
    }

    private void runNow() {
        DbConfig.ScheduledTask task = formTask();
        if (task == null) {
            return;
        }
        status.setForeground(DbTheme.textMuted());
        status.setText("Running '" + task.name() + "'…");
        service.runNow(task);
    }
}
