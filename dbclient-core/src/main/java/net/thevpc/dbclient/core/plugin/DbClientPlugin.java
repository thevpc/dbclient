package net.thevpc.dbclient.core.plugin;

/**
 * Core micro-kernel plugin contract. A plugin registers capabilities into the registry exposed
 * by {@link DbClientContext} from {@link #init(DbClientContext)}: JDBC driver providers, result
 * exporters, or (through {@code DbDesktopPlugin} in dbclient-desktop) UI actions.
 * <p>
 * External plugins are discovered with Nuts {@code NClassLoader} + {@code NServiceLoader}. Put
 * the implementation class name in
 * {@code META-INF/services/net.thevpc.dbclient.core.plugin.DbClientPlugin} and install/publish
 * the artifact to a Maven repository visible to Nuts. No jar folders are scanned.
 */
public interface DbClientPlugin {
    String id();

    default String name() {
        return id();
    }

    default String version() {
        return "1.0.0";
    }

    default String description() {
        return "";
    }

    /**
     * Plugins this plugin depends on: plugin id to optional minimum version (empty = any).
     * The kernel initializes dependencies first and skips plugins with missing/incompatible
     * requirements with a warning.
     */
    default java.util.Map<String, String> requiredPlugins() {
        return java.util.Map.of();
    }

    default void init(DbClientContext context) {
    }

    default void dispose() {
    }
}
