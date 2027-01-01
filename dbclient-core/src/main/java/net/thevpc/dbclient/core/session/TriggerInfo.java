package net.thevpc.dbclient.core.session;

/** Database trigger metadata (best effort via information_schema). */
public record TriggerInfo(String schema, String name, String table, String event) {
}
