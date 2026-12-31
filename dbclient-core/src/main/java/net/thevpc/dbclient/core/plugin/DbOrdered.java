package net.thevpc.dbclient.core.plugin;

/** Extension point with deterministic sort order (lower values first). */
public interface DbOrdered {
    default int order() {
        return 100;
    }
}
