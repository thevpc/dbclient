package net.thevpc.dbclient.core.sql;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Factory and built-in definitions of database dialects. */
public final class DbDialects {
    public static final List<String> BASE_KEYWORDS = List.of(
            "SELECT", "FROM", "WHERE", "INSERT", "INTO", "VALUES", "UPDATE", "SET", "DELETE",
            "CREATE", "TABLE", "VIEW", "INDEX", "SEQUENCE", "SCHEMA", "DATABASE", "USER", "ROLE",
            "ALTER", "DROP", "TRUNCATE", "RENAME", "JOIN", "LEFT", "RIGHT", "FULL", "INNER",
            "OUTER", "CROSS", "NATURAL", "ON", "USING", "GROUP", "BY", "ORDER", "HAVING", "LIMIT",
            "OFFSET", "UNION", "ALL", "DISTINCT", "AS", "AND", "OR", "NOT", "NULL", "IS", "IN",
            "EXISTS", "BETWEEN", "LIKE", "ILIKE", "CASE", "WHEN", "THEN", "ELSE", "END", "PRIMARY",
            "KEY", "FOREIGN", "REFERENCES", "DEFAULT", "CONSTRAINT", "UNIQUE", "CHECK", "WITH",
            "RECURSIVE", "ASC", "DESC", "RETURNING", "INTERSECT", "EXCEPT", "MINUS", "PRAGMA",
            "EXPLAIN", "PLAN", "BEGIN", "COMMIT", "ROLLBACK", "TRANSACTION", "SAVEPOINT",
            "CASCADE", "RESTRICT", "IF", "REPLACE", "TOP", "FETCH", "FIRST", "NEXT", "ROWS",
            "ONLY", "OVER", "PARTITION", "WINDOW", "GRANT", "REVOKE", "LOCK", "UNLOCK", "ANALYZE",
            "VACUUM", "COPY", "LOAD", "EXTENSION", "MATERIALIZED", "TEMPORARY", "TEMP", "COMMENT",
            "DOMAIN", "TYPE", "TRIGGER", "PROCEDURE", "FUNCTION", "RETURNS", "LANGUAGE", "CALL",
            "EXEC", "EXECUTE", "MERGE", "MATCHED", "IDENTITY", "AUTO_INCREMENT", "AUTOINCREMENT",
            "GENERATED", "ALWAYS", "STORED", "VIRTUAL", "COLLATE", "CHARACTER", "VARYING",
            "PRECISION", "NUMERIC", "DECIMAL", "INTEGER", "BIGINT", "SMALLINT", "VARCHAR", "CHAR",
            "TEXT", "BOOLEAN", "DATE", "TIME", "TIMESTAMP", "INTERVAL", "BLOB", "CLOB", "JSON",
            "JSONB", "UUID", "SERIAL", "BIGSERIAL", "LONG", "FLOAT", "DOUBLE", "REAL", "BIT"
    );
    public static final List<String> BASE_FUNCTIONS = List.of(
            "COUNT", "SUM", "AVG", "MIN", "MAX", "COALESCE", "NULLIF", "GREATEST", "LEAST",
            "LOWER", "UPPER", "LENGTH", "CHAR_LENGTH", "SUBSTRING", "TRIM", "LTRIM", "RTRIM",
            "CONCAT", "REPLACE", "ROUND", "TRUNC", "ABS", "FLOOR", "CEIL", "CEILING", "MOD",
            "POWER", "SQRT", "NOW", "CURRENT_DATE", "CURRENT_TIME", "CURRENT_TIMESTAMP",
            "CAST", "CONVERT", "ROW_NUMBER", "RANK", "DENSE_RANK", "LAG", "LEAD", "FIRST_VALUE",
            "LAST_VALUE", "ARRAY_AGG", "STRING_AGG", "JSON_AGG"
    );

    private DbDialects() {
    }

    public static DbDialect generic() {
        return builtin("generic", "limit", "double");
    }

    public static DbDialect forProvider(String providerId, String limitStyle) {
        return builtin(providerId == null ? "generic" : providerId.toLowerCase(Locale.ROOT),
                limitStyle == null ? "limit" : limitStyle, null);
    }

    public static DbDialect get(String id) {
        return builtin(id == null ? "generic" : id.toLowerCase(Locale.ROOT), null, null);
    }

    private static DbDialect builtin(String id, String limitStyle, String quoteStyle) {
        return switch (id) {
            case "postgresql", "postgres" -> new StandardDialect("postgresql", "limit", "double",
                    List.of("ILIKE", "RETURNING", "SERIAL", "BIGSERIAL", "JSONB", "CONFLICT", "DO",
                            "NOTHING", "MATERIALIZED", "LATERAL", "FILTER", "WITHIN", "GENERATED"),
                    List.of("NOW", "DATE_TRUNC", "TO_CHAR", "TO_DATE", "TO_TIMESTAMP", "EXTRACT",
                            "AGE", "GENERATE_SERIES", "JSONB_BUILD_OBJECT", "JSONB_EXTRACT_PATH_TEXT",
                            "REGEXP_REPLACE", "SPLIT_PART", "MD5", "ENCODE", "DECODE", "UNNEST"),
                    "EXPLAIN ", true, "limit", true, false);
            case "mysql", "mariadb" -> new StandardDialect(id, "limit", "backtick",
                    List.of("SHOW", "DESCRIBE", "USE", "DATABASES", "TABLES", "COLUMNS", "ENGINE",
                            "CHARSET", "AUTO_INCREMENT", "ON", "DUPLICATE", "KEY", "STRAIGHT_JOIN",
                            "SQL_CALC_FOUND_ROWS", "LIMIT"),
                    List.of("IFNULL", "DATE_FORMAT", "STR_TO_DATE", "UNIX_TIMESTAMP", "FROM_UNIXTIME",
                            "GROUP_CONCAT", "FIND_IN_SET", "LOCATE", "INSTR", "LAST_INSERT_ID",
                            "CONCAT_WS", "JSON_EXTRACT", "JSON_OBJECT", "JSON_ARRAY"),
                    "EXPLAIN ", true, "limit", true, true);
            case "oracle" -> new StandardDialect("oracle", "oracle", "double",
                    List.of("ROWNUM", "SYSDATE", "SYSTIMESTAMP", "CONNECT", "START", "PRIOR", "NOCYCLE",
                            "MINUS", "VARCHAR2", "NVARCHAR2", "NUMBER", "CLOB", "BLOB", "RAW",
                            "TABLESPACE", "SEQUENCE", "NEXTVAL", "CURRVAL", "DUAL", "MERGE", "FLASHBACK"),
                    List.of("NVL", "NVL2", "DECODE", "SYSDATE", "SYSTIMESTAMP", "TO_CHAR", "TO_DATE",
                            "TO_NUMBER", "TO_TIMESTAMP", "ADD_MONTHS", "MONTHS_BETWEEN", "TRUNC",
                            "LISTAGG", "INSTR", "SUBSTR", "REGEXP_LIKE", "REGEXP_REPLACE"),
                    "EXPLAIN PLAN FOR ", true, "oracle", true, false);
            case "sqlserver", "mssql" -> new StandardDialect("sqlserver", "mssql", "bracket",
                    List.of("TOP", "IDENTITY", "GO", "NOLOCK", "HOLDLOCK", "UPDLOCK", "ROWLOCK",
                            "OUTPUT", "INSERTED", "DELETED", "PIVOT", "UNPIVOT", "APPLY", "CROSS",
                            "TRY_CAST", "TRY_CONVERT", "IIF", "NVARCHAR", "DATETIME", "DATETIME2",
                            "UNIQUEIDENTIFIER", "BIT"),
                    List.of("ISNULL", "GETDATE", "GETUTCDATE", "DATEADD", "DATEDIFF", "DATEPART",
                            "LEN", "CHARINDEX", "PATINDEX", "STUFF", "STRING_AGG", "TRIM",
                            "SCOPE_IDENTITY", "NEWID", "FORMAT", "CONVERT", "TRY_CAST"),
                    "SET SHOWPLAN_ALL ON; ", false, "mssql", true, true);
            case "sqlite" -> new StandardDialect("sqlite", "limit", "double",
                    List.of("PRAGMA", "AUTOINCREMENT", "ATTACH", "DETACH", "WITHOUT", "ROWID",
                            "GLOB", "REGEXP", "MATCH", "VIRTUAL", "INDEXED", "ABORT", "FAIL", "IGNORE"),
                    List.of("IFNULL", "GROUP_CONCAT", "DATE", "DATETIME", "STRFTIME", "JULIANDAY",
                            "TOTAL", "INSTR", "SUBSTR", "HEX", "RANDOM", "RANDOMBLOB", "TYPEOF"),
                    "EXPLAIN QUERY PLAN ", true, "limit", false, false);
            case "h2" -> new StandardDialect("h2", "limit", "double",
                    List.of("AUTO_INCREMENT", "IDENTITY", "MERGE", "CSVREAD", "CSVWRITE", "LINK_SCHEMA",
                            "RUNSCRIPT", "SCRIPT", "SET", "MODE", "VALUES"),
                    List.of("NVL", "IFNULL", "FORMATDATETIME", "PARSEDATETIME", "ARRAY_AGG",
                            "STRINGAGG", "JSON_OBJECT", "JSON_ARRAY", "RANDOM_UUID", "H2VERSION"),
                    "EXPLAIN ", true, "limit", true, false);
            case "derby" -> new StandardDialect("derby", "fetch", "double",
                    List.of("IDENTITY", "CURRENT", "SCHEMA", "SYSCS_UTIL", "SYSCS_DIAG", "STATEMENTCACHE"),
                    List.of("SYSCS_UTIL", "YEAR", "MONTH", "DAY", "HOUR", "MINUTE", "SECOND",
                            "TIMESTAMPADD", "TIMESTAMPDIFF", "LOCATE", "LENGTH"),
                    "EXPLAIN ", false, "fetch", true, false);
            case "hsqldb" -> new StandardDialect("hsqldb", "limit", "double",
                    List.of("TOP", "LIMIT", "SEQUENCE", "IDENTITY", "MEMORY", "CACHED", "TEXT",
                            "SHUTDOWN", "CHECKPOINT", "SCRIPT"),
                    List.of("IFNULL", "COALESCE", "TO_CHAR", "TO_DATE", "CURDATE", "CURTIME",
                            "NOW", "RAND", "RANDOM", "ROUNDMAGIC"),
                    "EXPLAIN PLAN FOR ", true, "limit", true, false);
            default -> new StandardDialect(id, limitStyle == null ? "limit" : limitStyle,
                    quoteStyle, List.of(), List.of(),
                    "EXPLAIN ", true, limitStyle == null ? "limit" : limitStyle, true, false);
        };
    }

    private static final class StandardDialect implements DbDialect {
        private final String id;
        private final String limitStyle;
        private final String quoteStyle;
        private final List<String> keywords;
        private final List<String> functions;
        private final String explainPrefix;
        private final boolean supportsExplain;
        private final boolean supportsSchemas;
        private final boolean goBatch;
        private final boolean delimiterDirective;

        private StandardDialect(String id, String limitStyle, String quoteStyle,
                                List<String> extraKeywords, List<String> extraFunctions,
                                String explainPrefix, boolean supportsExplain, String previewStyle,
                                boolean supportsSchemas, boolean goBatch) {
            this.id = id;
            this.limitStyle = previewStyle;
            this.quoteStyle = quoteStyle == null ? (limitStyle.equals("mysql") ? "backtick" : "double") : quoteStyle;
            Set<String> k = new LinkedHashSet<>(BASE_KEYWORDS);
            k.addAll(extraKeywords);
            this.keywords = List.copyOf(k);
            Set<String> f = new LinkedHashSet<>(BASE_FUNCTIONS);
            f.addAll(extraFunctions);
            this.functions = List.copyOf(f);
            this.explainPrefix = explainPrefix;
            this.supportsExplain = supportsExplain;
            this.supportsSchemas = supportsSchemas;
            this.goBatch = goBatch;
            this.delimiterDirective = id.equals("mysql") || id.equals("mariadb");
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public List<String> keywords() {
            return keywords;
        }

        @Override
        public List<String> functions() {
            return functions;
        }

        @Override
        public String quoteIdentifier(String identifier) {
            String value = identifier == null ? "" : identifier;
            return switch (quoteStyle) {
                case "backtick" -> "`" + value.replace("`", "``") + "`";
                case "bracket" -> "[" + value.replace("]", "]]") + "]";
                default -> "\"" + value.replace("\"", "\"\"") + "\"";
            };
        }

        @Override
        public String explainSql(String sql) {
            return explainPrefix + sql;
        }

        @Override
        public boolean supportsExplain() {
            return supportsExplain;
        }

        @Override
        public String previewSql(String schema, String table, int maxRows) {
            String qualified = qualifiedName(schema, table);
            int limit = maxRows <= 0 ? 100 : maxRows;
            return switch (limitStyle) {
                case "oracle" -> "SELECT * FROM " + qualified + " FETCH FIRST " + limit + " ROWS ONLY";
                case "mssql" -> "SELECT TOP " + limit + " * FROM " + qualified;
                case "fetch" -> "SELECT * FROM " + qualified + " FETCH FIRST " + limit + " ROWS ONLY";
                default -> "SELECT * FROM " + qualified + " LIMIT " + limit;
            };
        }

        @Override
        public boolean supportsSchemas() {
            return supportsSchemas;
        }

        @Override
        public Set<String> systemSchemas() {
            Set<String> s = new LinkedHashSet<>(DbDialect.super.systemSchemas());
            switch (id) {
                case "postgresql" -> {
                    s.add("PG_CATALOG");
                    s.add("PG_TOAST");
                    s.add("INFORMATION_SCHEMA");
                }
                case "mysql", "mariadb" -> {
                    s.add("MYSQL");
                    s.add("PERFORMANCE_SCHEMA");
                    s.add("SYS");
                    s.add("INFORMATION_SCHEMA");
                }
                case "oracle" -> {
                    s.add("SYS");
                    s.add("SYSTEM");
                    s.add("CTXSYS");
                    s.add("XDB");
                    s.add("MDSYS");
                    s.add("OUTLN");
                    s.add("DBSNMP");
                    s.add("APPQOSSYS");
                }
                case "sqlserver" -> {
                    s.add("SYS");
                    s.add("INFORMATION_SCHEMA");
                }
                case "h2" -> s.add("INFORMATION_SCHEMA");
                case "derby" -> {
                    s.add("SYS");
                    s.add("SYSIBM");
                    s.add("SYSCS_DIAG");
                    s.add("SYSCS_UTIL");
                }
                default -> {
                }
            }
            return s;
        }

        @Override
        public boolean supportsGoBatch() {
            return goBatch;
        }

        @Override
        public boolean supportsDelimiterDirective() {
            return delimiterDirective;
        }

        @Override
        public char quoteOpen() {
            return switch (quoteStyle) {
                case "backtick" -> '`';
                case "bracket" -> '[';
                default -> '"';
            };
        }

        @Override
        public char quoteClose() {
            return switch (quoteStyle) {
                case "backtick" -> '`';
                case "bracket" -> ']';
                default -> '"';
            };
        }

        @Override
        public char quoteEscape() {
            return quoteOpen();
        }
    }
}
