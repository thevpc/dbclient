# Porting legacy PRS / NetBeans plugins to dbclient plugins

Legacy dbclient 0.5.x plugins were NetBeans/PRS modules described by `plugin.xml` and loaded
from a local plugin folder with a custom `URLClassLoader`. The modern app has **no plugin folder,
no `plugin.xml` and no legacy PRS runtime**. Plugins are ordinary Maven artifacts discovered by
Nuts (`NClassLoader` + `NServiceLoader`) from Maven/Nuts coordinates.

## Concept mapping

| Legacy plugin.xml / PRS concept | Modern replacement |
| --- | --- |
| `plugin.xml` descriptor + module jar in a plugins folder | `META-INF/services/net.thevpc.dbclient.core.plugin.DbClientPlugin` + Maven coordinate |
| `Plugin` class / `PluginManager` lifecycle | `DbClientPlugin` (`id`, `name`, `version`, `description`, `init`, `dispose`) and optional `DbDesktopPlugin.initDesktop` |
| `<driver>` / database plugin | `DbDriverProvider` registered into `DbClientContext.registry()` |
| Result exporter | `DbResultExporter` |
| Table importer | `DbTableImporter` |
| Sidebar/explorer context menu action | `DbExplorerAction` |
| Tools / workspace menu action | `DbWorkspaceAction` |
| SQL editor action | `DbSqlEditorAction` |
| Extra result tab/view | `DbResultViewProvider` |
| Preferences / settings panel | Persist values through `DbClientContext.config().get/set` (or expose a dialog action) |
| Localized `.properties` bundles | Use `DbI18n.tr(...)` in UI code (bundled en/fr/de/nl/ar fallback to English) |

## Step-by-step

1. Create a Maven module with `provided` dependencies on
   `net.thevpc.dbclient:dbclient-core:1.2.0.0` and (for UI contributions)
   `net.thevpc.dbclient:dbclient-desktop:1.2.0.0`.
2. Implement `DbClientPlugin` (headless) or `DbDesktopPlugin` (UI). IDs should be stable,
   namespaced strings such as `com.acme.dbclient.myplugin`.
3. Register extensions from `init` / `initDesktop`:

```java
public final class MyPlugin implements DbDesktopPlugin {
    @Override public String id() { return "com.acme.dbclient.myplugin"; }

    @Override
    public void init(DbClientContext context) {
        context.registry().register(DbResultExporter.class, new MyExporter());
        context.registry().register(DbDriverProvider.class, new MyDriverProvider());
    }

    @Override
    public void initDesktop(DbDesktopContext context) {
        context.registry().register(DbWorkspaceAction.class, new MyWorkspaceAction());
    }
}
```

4. Add `src/main/resources/META-INF/services/net.thevpc.dbclient.core.plugin.DbClientPlugin`
   containing the fully qualified plugin class name.
5. Build and `mvn install` (or publish to a repository visible to Nuts).
6. Load it with `--plugins=group:artifact:version`, configure it in **Tools → Plugins…**, or
   add it to the plugin catalog (see below). Nuts resolves transitive dependencies.

## Catalog discovery

The Plugins dialog lists entries from a bundled catalog (`plugin-catalog.tsv` on the classpath)
and optionally a custom catalog configured with `plugins.catalog=<path-or-http-url>` in
`~/.dbclient/dbclient.properties`. A catalog is a UTF-8 TSV file with columns:

```text
id<TAB>name<TAB>coordinate<TAB>category<TAB>description
```

Installing an entry simply adds its Maven/Nuts coordinate to the configuration and triggers the
same hot reload path as manual coordinates.

## Migration checklist for legacy plugins

- Remove `plugin.xml`, NetBeans module metadata and any references to PRS/`thevpc-common-prs`.
- Replace `PluginManager`/`Plugin` lifecycle methods with `DbClientPlugin.init`/`dispose`.
- Replace direct Swing menu injection with the SPI interfaces above; all actions receive a
  `DbActionContext` / `DbSqlActionContext` carrying the active shell, session, table and result.
- Move icons to vector keys (`iconKey()`), or paint your own `Icon` in your action/view.
- Replace hard-coded UI strings with `DbI18n.tr("Your text")` where practical.
- Remember old PRS plugins are **not binary-compatible** with the new SPI; port the source.
- Never copy jars into a plugin folder: publish the artifact to Maven/Nuts and use coordinates.

See the working examples in `examples/dbclient-plugin-hello` (exporter, demo driver provider,
result view, explorer/editor/workspace actions) and `examples/dbclient-plugin-excel`
(XLSX export and XLSX/XLS import).
