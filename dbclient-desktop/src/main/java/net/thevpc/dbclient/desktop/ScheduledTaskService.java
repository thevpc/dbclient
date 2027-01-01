package net.thevpc.dbclient.desktop;

import net.thevpc.dbclient.core.config.DbConfig;
import net.thevpc.dbclient.core.model.DbConnectionInfo;
import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.core.session.QueryBatch;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Runs persisted SQL tasks on a recurring interval. Each execution uses a short-lived
 * {@link JdbcSession} (optionally backed by the connection pool) and records the outcome so
 * the UI can display progress and the query history remains complete.
 */
public final class ScheduledTaskService implements AutoCloseable {
    public record TaskRun(String taskId, String taskName, Instant startedAt, long durationMs,
                          boolean success, String message, int rows) {
    }

    private final DbClientKernel kernel;
    private final Map<String, ScheduledFuture<?>> futures = new ConcurrentHashMap<>();
    private final Map<String, TaskRun> lastRuns = new ConcurrentHashMap<>();
    private final List<Consumer<TaskRun>> listeners = new CopyOnWriteArrayList<>();
    private ScheduledExecutorService executor;
    private volatile boolean closed;

    public ScheduledTaskService(DbClientKernel kernel) {
        this.kernel = kernel;
    }

    public void addListener(Consumer<TaskRun> listener) {
        if (listener != null) {
            listeners.add(listener);
        }
    }

    public void removeListener(Consumer<TaskRun> listener) {
        listeners.remove(listener);
    }

    public TaskRun lastRun(String taskId) {
        return taskId == null ? null : lastRuns.get(taskId);
    }

    public synchronized void start() {
        if (closed) {
            return;
        }
        stopFutures();
        for (DbConfig.ScheduledTask task : kernel.config().scheduledTasks()) {
            if (task.enabled() && task.connectionId() != null && !task.connectionId().isBlank()
                    && task.sql() != null && !task.sql().isBlank()) {
                schedule(task);
            }
        }
    }

    /** Reloads all tasks from configuration and reschedules enabled ones. */
    public void reload() {
        start();
    }

    private synchronized void schedule(DbConfig.ScheduledTask task) {
        ScheduledFuture<?> old = futures.remove(task.id());
        if (old != null) {
            old.cancel(false);
        }
        if (!task.enabled() || task.intervalSeconds() <= 0) {
            return;
        }
        long delay = Math.max(1, task.intervalSeconds());
        futures.put(task.id(), executor().scheduleWithFixedDelay(() -> {
            if (!closed) {
                executeNow(task);
            }
        }, delay, delay, TimeUnit.SECONDS));
    }

    private ScheduledExecutorService executor() {
        if (executor == null) {
            executor = Executors.newScheduledThreadPool(1, r -> {
                Thread t = new Thread(r, "dbclient-scheduler");
                t.setDaemon(true);
                return t;
            });
        }
        return executor;
    }

    /** Executes a task immediately on the scheduler thread. */
    public void runNow(DbConfig.ScheduledTask task) {
        if (closed || task == null) {
            return;
        }
        executor().submit(() -> executeNow(task));
    }

    /** Executes a task synchronously (used by tests and "Run Now"). */
    public TaskRun executeNow(DbConfig.ScheduledTask task) {
        long start = System.nanoTime();
        Instant startedAt = Instant.now();
        boolean success = false;
        String message;
        int rows = 0;
        String taskName = task.name() == null || task.name().isBlank() ? task.id() : task.name();
        DbConnectionInfo info = kernel.config().connection(task.connectionId());
        if (info == null) {
            message = "Unknown connection: " + task.connectionId();
        } else {
            try (JdbcSession session = JdbcSession.open(info, kernel.driverManager())) {
                QueryBatch batch = session.executeScript(task.sql(),
                        kernel.config().maxRows(), kernel.config().queryTimeoutSeconds());
                success = batch.success();
                rows = batch.totalRows();
                message = success
                        ? batch.statementCount() + " statement(s), " + rows + " row(s)"
                        : batch.error();
                kernel.config().addHistory(new net.thevpc.dbclient.core.model.DbQueryHistoryEntry(
                        info.name(), task.sql(), startedAt, (System.nanoTime() - start) / 1_000_000L, success));
            } catch (RuntimeException e) {
                message = e.getMessage() == null ? e.toString() : e.getMessage();
            }
        }
        TaskRun run = new TaskRun(task.id(), taskName, startedAt,
                (System.nanoTime() - start) / 1_000_000L, success, message, rows);
        lastRuns.put(task.id(), run);
        for (Consumer<TaskRun> listener : new ArrayList<>(listeners)) {
            try {
                listener.accept(run);
            } catch (RuntimeException ignored) {
            }
        }
        return run;
    }

    private void stopFutures() {
        for (ScheduledFuture<?> f : futures.values()) {
            f.cancel(false);
        }
        futures.clear();
    }

    @Override
    public synchronized void close() {
        closed = true;
        stopFutures();
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
    }
}
