package net.thevpc.dbclient.core.sql;

import java.util.List;
import java.util.Set;

/** Database-specific SQL knowledge used by the editor, executor and metadata helpers. */
public interface DbDialect {
    String id();

    List<String> keywords();

    List<String> functions();

    String quoteIdentifier(String identifier);

    String explainSql(String sql);

    default boolean supportsExplain() {
        return true;
    }

    String previewSql(String schema, String table, int maxRows);

    default boolean supportsSchemas() {
        return true;
    }

    default Set<String> systemSchemas() {
        return Set.of("INFORMATION_SCHEMA", "PG_CATALOG", "PG_TOAST", "SYS", "SYSTEM", "SYSIBM",
                "SYSADMIN", "SQLJ", "MYSQL", "PERFORMANCE_SCHEMA", "SYSMAN", "CTXSYS", "XDB");
    }

    default boolean supportsGoBatch() {
        return false;
    }

    default boolean supportsDelimiterDirective() {
        return false;
    }

    default char quoteOpen() {
        return '"';
    }

    default char quoteClose() {
        return '"';
    }

    default char quoteEscape() {
        return '"';
    }

    default String commentPrefix() {
        return "--";
    }

    default String qualifiedName(String schema, String table) {
        return (schema == null || schema.isBlank() ? "" : quoteIdentifier(schema) + ".") + quoteIdentifier(table);
    }
}
