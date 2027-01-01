package net.thevpc.dbclient.core.session;

/** Stored procedure or function metadata. */
public record RoutineInfo(String schema, String name, String type, String remarks) {
}
