package net.thevpc.dbclient.core;

import net.thevpc.nuts.Nuts;
import net.thevpc.nuts.security.NSecureString;
import net.thevpc.nuts.security.NSecureToken;
import net.thevpc.nuts.security.NSecurityManager;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

class DbNutsKeychainTest {
    @Test
    void dbclientUsesNutsOsKeychainAgentWhenAvailable() throws Exception {
        Assumptions.assumeFalse(System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win"));
        Nuts.require();
        Path dir = Files.createTempDirectory("dbclient-keychain-test-");
        Path store = dir.resolve("store");
        Files.createDirectories(store);
        Path script = dir.resolve("secret-tool");
        String content = "#!/bin/sh\n"
                + "DIR='" + store.toAbsolutePath().toString().replace("'", "'\\''") + "'\n"
                + "case \"$1\" in\n"
                + "  store) cat > \"$DIR/$7\" ;;\n"
                + "  lookup) if [ -f \"$DIR/$5\" ]; then cat \"$DIR/$5\"; else exit 1; fi ;;\n"
                + "  clear) rm -f \"$DIR/$5\" ;;\n"
                + "  *) exit 2 ;;\n"
                + "esac\n";
        Files.write(script, content.getBytes(StandardCharsets.UTF_8));
        assertTrue(script.toFile().setExecutable(true));
        String oldBackend = System.getProperty("nuts.keychain.backend");
        String oldCommand = System.getProperty("nuts.keychain.command");
        try {
            System.setProperty("nuts.keychain.backend", "secret-tool");
            System.setProperty("nuts.keychain.command", script.toAbsolutePath().toString());
            NSecurityManager security = NSecurityManager.of();
            NSecureToken token;
            try (NSecureString secret = NSecureString.ofUnsecure("db-password")) {
                token = security.addSecret(secret, "os-keychain#1");
            }
            assertEquals("os-keychain#1", token.agentId());
            final String[] got = new String[1];
            security.callWithSecret(token, (id, secret, env) -> {
                got[0] = secret.callWithContent(chars -> new String(chars));
                return null;
            });
            assertEquals("db-password", got[0]);
            assertTrue(security.removeCredentials(token));
        } finally {
            if (oldBackend == null) {
                System.clearProperty("nuts.keychain.backend");
            } else {
                System.setProperty("nuts.keychain.backend", oldBackend);
            }
            if (oldCommand == null) {
                System.clearProperty("nuts.keychain.command");
            } else {
                System.setProperty("nuts.keychain.command", oldCommand);
            }
        }
    }
}
