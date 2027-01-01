package net.thevpc.dbclient.core.sql;

import net.thevpc.dbclient.core.session.ForeignKeyInfo;
import net.thevpc.dbclient.core.session.IndexInfo;
import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.core.session.TableColumn;
import net.thevpc.dbclient.core.session.RoutineInfo;
import net.thevpc.dbclient.core.session.SequenceInfo;
import net.thevpc.dbclient.core.session.TableInfo;
import net.thevpc.dbclient.core.session.TriggerInfo;

import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** Generates dialect-aware DDL for tables including indexes and foreign keys. */
public final class SchemaDdlGenerator {
    private SchemaDdlGenerator() {
    }

    public static String generateTableDdl(JdbcSession session, TableInfo table) {
        return generateTableDdl(session, table, true);
    }

    public static String generateTableDdl(JdbcSession session, TableInfo table, boolean includeDependentObjects) {
        if (table.view()) {
            return generateViewDdl(session, table);
        }
        StringBuilder sb = new StringBuilder();
        List<TableColumn> cols = session.columns(table.catalog(), table.schema(), table.name());
        String qualified = (table.schema() == null || table.schema().isBlank() ? ""
                : session.quoteIdentifier(table.schema()) + ".")
                + session.quoteIdentifier(table.name());
        sb.append("CREATE TABLE ").append(qualified).append(" (\n");
        List<String> pk = new ArrayList<>();
        for (int i = 0; i < cols.size(); i++) {
            TableColumn c = cols.get(i);
            sb.append("    ").append(session.quoteIdentifier(c.name())).append(' ').append(columnType(c));
            if (!c.nullable() && !c.primaryKey()) {
                sb.append(" NOT NULL");
            }
            if (c.defaultValue() != null && !c.defaultValue().isBlank()) {
                sb.append(" DEFAULT ").append(c.defaultValue());
            }
            if (c.primaryKey()) {
                pk.add(session.quoteIdentifier(c.name()));
            }
            if (i + 1 < cols.size() || !pk.isEmpty()) {
                sb.append(',');
            }
            sb.append('\n');
        }
        if (!pk.isEmpty()) {
            sb.append("    PRIMARY KEY (").append(String.join(", ", pk)).append(")\n");
        }
        sb.append(");\n");
        if (includeDependentObjects) {
            List<String> pkCols = cols.stream().filter(TableColumn::primaryKey)
                    .map(c -> c.name().toLowerCase(Locale.ROOT)).toList();
            for (IndexInfo idx : session.indexes(table)) {
                List<String> idxCols = idx.columns().stream().map(s -> s.toLowerCase(Locale.ROOT)).toList();
                if (idx.unique() && !pkCols.isEmpty() && idxCols.containsAll(pkCols) && idxCols.size() == pkCols.size()) {
                    continue;
                }
                sb.append("CREATE ").append(idx.unique() ? "UNIQUE " : "").append("INDEX ")
                        .append(session.quoteIdentifier(idx.name())).append(" ON ").append(qualified)
                        .append(" (").append(idx.columns().stream().map(session::quoteIdentifier)
                                .reduce((a, b) -> a + ", " + b).orElse("")).append(");\n");
            }
            for (ForeignKeyInfo fk : session.foreignKeys(table)) {
                sb.append("ALTER TABLE ").append(qualified).append(" ADD CONSTRAINT ")
                        .append(session.quoteIdentifier(fk.name())).append(" FOREIGN KEY (")
                        .append(fk.columns().stream().map(session::quoteIdentifier).reduce((a, b) -> a + ", " + b).orElse(""))
                        .append(") REFERENCES ")
                        .append(fk.refSchema() == null || fk.refSchema().isBlank() ? ""
                                : session.quoteIdentifier(fk.refSchema()) + ".")
                        .append(session.quoteIdentifier(fk.refTable())).append(" (")
                        .append(fk.refColumns().stream().map(session::quoteIdentifier).reduce((a, b) -> a + ", " + b).orElse(""))
                        .append(")");
                if (fk.updateRule() != null && !fk.updateRule().isBlank() && !fk.updateRule().equalsIgnoreCase("NO ACTION")) {
                    sb.append(" ON UPDATE ").append(fk.updateRule());
                }
                if (fk.deleteRule() != null && !fk.deleteRule().isBlank() && !fk.deleteRule().equalsIgnoreCase("NO ACTION")) {
                    sb.append(" ON DELETE ").append(fk.deleteRule());
                }
                sb.append(";\n");
            }
        }
        return sb.toString();
    }


    public static String generateViewDdl(JdbcSession session, TableInfo view) {
        String qualified = (view.schema() == null || view.schema().isBlank() ? ""
                : session.quoteIdentifier(view.schema()) + ".")
                + session.quoteIdentifier(view.name());
        String definition = session.viewDefinition(view);
        if (definition == null || definition.isBlank()) {
            return "-- View definition is not exposed by the driver for " + qualified + "\n";
        }
        String d = definition.trim();
        String upper = d.toUpperCase(Locale.ROOT);
        if (upper.startsWith("SELECT") || upper.startsWith("WITH")) {
            return "CREATE VIEW " + qualified + " AS\n" + d + (d.endsWith(";") ? "" : ";") + "\n";
        }
        if (d.regionMatches(true, 0, "CREATE", 0, 6)) {
            return d + (d.endsWith(";") ? "" : ";") + "\n";
        }
        return d.endsWith(";") ? d + "\n" : d + ";\n";
    }

    public static String generateTriggerDdl(JdbcSession session, TriggerInfo trigger) {
        String qualified = (trigger.schema() == null || trigger.schema().isBlank() ? ""
                : session.quoteIdentifier(trigger.schema()) + ".")
                + session.quoteIdentifier(trigger.name());
        String definition = session.triggerDefinition(trigger);
        if (definition == null || definition.isBlank()) {
            return "-- Trigger definition is not exposed by the driver for " + qualified + "\n"
                    + "DROP TRIGGER " + qualified + ";\n";
        }
        String d = definition.trim();
        return d + (d.endsWith(";") ? "" : ";") + "\n";
    }

    public static String generateRoutineDdl(JdbcSession session, RoutineInfo routine) {
        String qualified = (routine.schema() == null || routine.schema().isBlank() ? ""
                : session.quoteIdentifier(routine.schema()) + ".")
                + session.quoteIdentifier(routine.name());
        String definition = session.routineDefinition(routine);
        if (definition == null || definition.isBlank()) {
            return "-- Routine definition is not exposed by the driver for " + qualified
                    + " (" + routine.type() + ")\n"
                    + "DROP " + routine.type() + " " + qualified + ";\n";
        }
        String d = definition.trim();
        return d + (d.endsWith(";") ? "" : ";") + "\n";
    }

    public static String generateSequenceDdl(JdbcSession session, SequenceInfo sequence) {
        String qualified = (sequence.schema() == null || sequence.schema().isBlank() ? ""
                : session.quoteIdentifier(sequence.schema()) + ".")
                + session.quoteIdentifier(sequence.name());
        return "CREATE SEQUENCE " + qualified + ";\n";
    }


    /**
     * Generates a complete DDL script for all tables, views, sequences, routines and triggers
     * exposed by the session, optionally restricted to one schema. Object creation order is
     * deterministic: tables first, then sequences, views, routines and triggers.
     */
    public static String generateSchemaDdl(JdbcSession session) {
        return generateSchemaDdl(session, null);
    }

    public static String generateSchemaDdl(JdbcSession session, String schema) {
        StringBuilder sb = new StringBuilder();
        String label = schema == null || schema.isBlank() ? "all schemas" : schema;
        sb.append("-- dbclient schema DDL (").append(label).append(")\n");
        List<TableInfo> tables = session.tables();
        boolean narrow = schema != null && !schema.isBlank();
        List<TableInfo> ordered = new ArrayList<>();
        for (TableInfo t : tables) {
            if (!t.view() && (!narrow || matchesSchema(t.schema(), schema))) {
                ordered.add(t);
            }
        }
        for (TableInfo t : tables) {
            if (t.view() && (!narrow || matchesSchema(t.schema(), schema))) {
                ordered.add(t);
            }
        }
        for (TableInfo t : ordered) {
            sb.append('\n').append(t.view() ? generateViewDdl(session, t) : generateTableDdl(session, t));
        }
        for (SequenceInfo seq : session.sequences()) {
            if (!narrow || matchesSchema(seq.schema(), schema)) {
                sb.append('\n').append(generateSequenceDdl(session, seq));
            }
        }
        for (RoutineInfo routine : session.routines()) {
            if (!narrow || matchesSchema(routine.schema(), schema)) {
                String ddl = generateRoutineDdl(session, routine);
                if (!ddl.startsWith("--") || ddl.contains("CREATE")) {
                    sb.append('\n').append(ddl);
                }
            }
        }
        for (TriggerInfo trigger : session.triggers()) {
            if (!narrow || matchesSchema(trigger.schema(), schema)) {
                String ddl = generateTriggerDdl(session, trigger);
                if (!ddl.startsWith("--")) {
                    sb.append('\n').append(ddl);
                }
            }
        }
        return sb.toString();
    }

    private static boolean matchesSchema(String value, String schema) {
        return value != null && value.equalsIgnoreCase(schema);
    }


    public static String createIndexSql(JdbcSession session, TableInfo table, String indexName,
                                       List<String> columns, boolean unique) {
        if (columns == null || columns.isEmpty()) {
            throw new net.thevpc.dbclient.core.DbClientException("At least one index column is required");
        }
        String qualified = (table.schema() == null || table.schema().isBlank() ? ""
                : session.quoteIdentifier(table.schema()) + ".")
                + session.quoteIdentifier(table.name());
        String name = indexName == null || indexName.isBlank()
                ? "idx_" + table.name() + "_" + columns.get(0) : indexName.trim();
        return "CREATE " + (unique ? "UNIQUE " : "") + "INDEX " + session.quoteIdentifier(name)
                + " ON " + qualified + " ("
                + columns.stream().map(session::quoteIdentifier).reduce((a, b) -> a + ", " + b).orElse("")
                + ");\n";
    }

    public static String dropIndexSql(JdbcSession session, TableInfo table, String indexName) {
        String dialect = session.dialect() == null ? "" : session.dialect().id();
        String name = session.quoteIdentifier(indexName);
        if (table != null && (dialect.equals("mysql") || dialect.equals("mariadb") || dialect.equals("sqlserver"))) {
            String qualified = (table.schema() == null || table.schema().isBlank() ? ""
                    : session.quoteIdentifier(table.schema()) + ".")
                    + session.quoteIdentifier(table.name());
            if (dialect.equals("sqlserver")) {
                return "DROP INDEX " + name + " ON " + qualified + ";\n";
            }
            return "DROP INDEX " + name + " ON " + qualified + ";\n";
        }
        String qualified = table != null && table.schema() != null && !table.schema().isBlank()
                ? session.quoteIdentifier(table.schema()) + "." + name
                : name;
        return "DROP INDEX " + qualified + ";\n";
    }


    public static String createForeignKeySql(JdbcSession session, TableInfo table, String constraintName,
                                             List<String> columns, TableInfo refTable, List<String> refColumns,
                                             String onDelete, String onUpdate) {
        if (columns == null || columns.isEmpty() || refColumns == null || refColumns.isEmpty()) {
            throw new net.thevpc.dbclient.core.DbClientException("Source and referenced columns are required");
        }
        if (columns.size() != refColumns.size()) {
            throw new net.thevpc.dbclient.core.DbClientException("Source and referenced column counts must match");
        }
        String qualified = (table.schema() == null || table.schema().isBlank() ? ""
                : session.quoteIdentifier(table.schema()) + ".")
                + session.quoteIdentifier(table.name());
        String refQualified = (refTable.schema() == null || refTable.schema().isBlank() ? ""
                : session.quoteIdentifier(refTable.schema()) + ".")
                + session.quoteIdentifier(refTable.name());
        String name = constraintName == null || constraintName.isBlank()
                ? "fk_" + table.name() + "_" + refTable.name() : constraintName.trim();
        StringBuilder sb = new StringBuilder("ALTER TABLE ").append(qualified)
                .append(" ADD CONSTRAINT ").append(session.quoteIdentifier(name))
                .append(" FOREIGN KEY (")
                .append(columns.stream().map(session::quoteIdentifier).reduce((a, b) -> a + ", " + b).orElse(""))
                .append(") REFERENCES ").append(refQualified).append(" (")
                .append(refColumns.stream().map(session::quoteIdentifier).reduce((a, b) -> a + ", " + b).orElse(""))
                .append(")");
        if (onDelete != null && !onDelete.isBlank() && !onDelete.equalsIgnoreCase("NO ACTION")) {
            sb.append(" ON DELETE ").append(onDelete.trim().toUpperCase(Locale.ROOT));
        }
        if (onUpdate != null && !onUpdate.isBlank() && !onUpdate.equalsIgnoreCase("NO ACTION")) {
            sb.append(" ON UPDATE ").append(onUpdate.trim().toUpperCase(Locale.ROOT));
        }
        return sb.append(";\n").toString();
    }

    public static String dropForeignKeySql(JdbcSession session, TableInfo table, String constraintName) {
        String qualified = (table.schema() == null || table.schema().isBlank() ? ""
                : session.quoteIdentifier(table.schema()) + ".")
                + session.quoteIdentifier(table.name());
        String dialect = session.dialect() == null ? "" : session.dialect().id();
        String name = session.quoteIdentifier(constraintName);
        if (dialect.equals("mysql") || dialect.equals("mariadb")) {
            return "ALTER TABLE " + qualified + " DROP FOREIGN KEY " + name + ";\n";
        }
        return "ALTER TABLE " + qualified + " DROP CONSTRAINT " + name + ";\n";
    }

    public static String dropObjectSql(JdbcSession session, String kind, String schema, String name) {
        String qualified = (schema == null || schema.isBlank() ? "" : session.quoteIdentifier(schema) + ".")
                + session.quoteIdentifier(name);
        return "DROP " + kind.toUpperCase(Locale.ROOT) + " " + qualified + ";\n";
    }

    public static String columnType(TableColumn c) {
        String type = c.typeName() == null || c.typeName().isBlank() ? "VARCHAR" : c.typeName();
        int jdbcType = c.jdbcType();
        boolean sized = switch (jdbcType) {
            case Types.VARCHAR, Types.NVARCHAR, Types.CHAR, Types.NCHAR, Types.BINARY, Types.VARBINARY -> true;
            case Types.DECIMAL, Types.NUMERIC -> true;
            default -> false;
        };
        if (sized && c.size() > 0) {
            if ((jdbcType == Types.DECIMAL || jdbcType == Types.NUMERIC) && c.decimalDigits() > 0) {
                return type + "(" + c.size() + "," + c.decimalDigits() + ")";
            }
            return type + "(" + c.size() + ")";
        }
        return type;
    }

    public static String dropSql(JdbcSession session, TableInfo table) {
        String qualified = (table.schema() == null || table.schema().isBlank() ? ""
                : session.quoteIdentifier(table.schema()) + ".")
                + session.quoteIdentifier(table.name());
        return "DROP " + (table.view() ? "VIEW " : "TABLE ") + qualified + ";\n";
    }

    public static String renameSql(JdbcSession session, TableInfo table, String newName) {
        String dialect = session.dialect() == null ? "" : session.dialect().id();
        if (dialect.equals("sqlserver")) {
            String full = (table.schema() == null || table.schema().isBlank() ? table.name()
                    : table.schema() + "." + table.name());
            return "EXEC sp_rename '" + full.replace("'", "''") + "', '"
                    + newName.replace("'", "''") + "';\n";
        }
        String qualified = (table.schema() == null || table.schema().isBlank() ? ""
                : session.quoteIdentifier(table.schema()) + ".")
                + session.quoteIdentifier(table.name());
        return "ALTER " + (table.view() ? "VIEW " : "TABLE ") + qualified + " RENAME TO "
                + session.quoteIdentifier(newName) + ";\n";
    }

    public static String addColumnSql(JdbcSession session, TableInfo table, String columnName, String type,
                                      boolean notNull, String defaultValue) {
        String qualified = (table.schema() == null || table.schema().isBlank() ? ""
                : session.quoteIdentifier(table.schema()) + ".")
                + session.quoteIdentifier(table.name());
        StringBuilder sb = new StringBuilder("ALTER TABLE ").append(qualified)
                .append(" ADD ").append(session.quoteIdentifier(columnName)).append(' ')
                .append(type == null || type.isBlank() ? "VARCHAR(255)" : type.trim());
        if (notNull) {
            sb.append(" NOT NULL");
        }
        if (defaultValue != null && !defaultValue.isBlank()) {
            sb.append(" DEFAULT ").append(defaultValue.trim());
        }
        return sb.append(";\n").toString();
    }

    public static String dropColumnSql(JdbcSession session, TableInfo table, String columnName) {
        String qualified = (table.schema() == null || table.schema().isBlank() ? ""
                : session.quoteIdentifier(table.schema()) + ".")
                + session.quoteIdentifier(table.name());
        return "ALTER TABLE " + qualified + " DROP COLUMN " + session.quoteIdentifier(columnName) + ";\n";
    }

    public static String renameColumnSql(JdbcSession session, TableInfo table, String oldName, String newName) {
        String qualified = (table.schema() == null || table.schema().isBlank() ? ""
                : session.quoteIdentifier(table.schema()) + ".")
                + session.quoteIdentifier(table.name());
        String dialect = session.dialect() == null ? "" : session.dialect().id();
        if (dialect.equals("sqlserver")) {
            String full = (table.schema() == null || table.schema().isBlank() ? table.name()
                    : table.schema() + "." + table.name()) + "." + oldName;
            return "EXEC sp_rename '" + full.replace("'", "''") + "', '"
                    + newName.replace("'", "''") + "', 'COLUMN';\n";
        }
        return "ALTER TABLE " + qualified + " RENAME COLUMN " + session.quoteIdentifier(oldName)
                + " TO " + session.quoteIdentifier(newName) + ";\n";
    }

    public static String cloneSql(JdbcSession session, TableInfo table, String newName) {
        String qualified = (table.schema() == null || table.schema().isBlank() ? ""
                : session.quoteIdentifier(table.schema()) + ".")
                + session.quoteIdentifier(table.name());
        String target = (table.schema() == null || table.schema().isBlank() ? ""
                : session.quoteIdentifier(table.schema()) + ".")
                + session.quoteIdentifier(newName);
        return "CREATE TABLE " + target + " AS SELECT * FROM " + qualified + ";\n";
    }
}
