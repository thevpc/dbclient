package net.thevpc.dbclient.core.spi;

import net.thevpc.dbclient.core.model.DbConnectionInfo;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SshTunnelTest {
    @Test
    void buildsSystemSshCommandForKeyOnlyConfigAlias() {
        DbConnectionInfo info = new DbConnectionInfo("ssh1", "SSH DB", "postgresql",
                "jdbc:postgresql://localhost:5432/app", "dbuser", "dbpass", true, false, "blue",
                10, "", "sslmode=disable",
                "prod-db-alias", 22, "ops", "", 15432, "~/.ssh/id_rsa2026", "");
        List<String> cmd = SshTunnel.buildSystemSshCommand(info, "localhost", 5432, 15432);
        assertEquals("ssh", cmd.get(0));
        assertTrue(cmd.contains("-N"));
        assertTrue(cmd.contains("-L"));
        assertTrue(cmd.contains("127.0.0.1:15432:localhost:5432"));
        assertTrue(cmd.contains("ops@prod-db-alias"));
        int i = cmd.indexOf("-i");
        assertTrue(i > 0);
        assertTrue(cmd.get(i + 1).endsWith("/.ssh/id_rsa2026"));
        assertFalse(cmd.stream().anyMatch(a -> a.contains("dbpass")));
    }

    @Test
    void omitsPortFlagForDefault22ButAddsForCustomPort() {
        DbConnectionInfo info = new DbConnectionInfo("ssh2", "SSH DB", "postgresql",
                "jdbc:postgresql://db.internal:5432/app", "u", "p", true, false, "blue",
                10, "", "ssh.jump=bastion;ssh.option.StrictHostKeyChecking=accept-new",
                "jump-host", 2222, "admin", "", 0, "", "");
        List<String> cmd = SshTunnel.buildSystemSshCommand(info, "db.internal", 5432, 15000);
        int p = cmd.indexOf("-p");
        assertTrue(p > 0);
        assertEquals("2222", cmd.get(p + 1));
        assertTrue(cmd.contains("admin@jump-host"));
        int j = cmd.indexOf("-J");
        assertTrue(j > 0);
        assertEquals("bastion", cmd.get(j + 1));
        assertTrue(cmd.contains("StrictHostKeyChecking=accept-new"));
    }

    @Test
    void buildsSocksAndHttpProxyCommands() {
        DbConnectionInfo socks = new DbConnectionInfo("px1", "Proxy", "postgresql",
                "jdbc:postgresql://db:5432/x", "u", "p", true, false, "blue",
                10, "", "proxy.type=socks5;proxy.host=127.0.0.1;proxy.port=1080",
                "ssh.example", 22, "ops", "", 0, "", "");
        List<String> cmd = SshTunnel.buildSystemSshCommand(socks, "db", 5432, 15000);
        assertTrue(cmd.stream().anyMatch(a -> a.startsWith("ProxyCommand=nc -X 5 -x 127.0.0.1:1080")), cmd::toString);
        DbConnectionInfo http = new DbConnectionInfo("px2", "Proxy", "postgresql",
                "jdbc:postgresql://db:5432/x", "u", "p", true, false, "blue",
                10, "", "proxy.type=http;proxy.host=proxy.local;proxy.port=3128",
                "ssh.example", 22, "ops", "", 0, "", "");
        List<String> hcmd = SshTunnel.buildSystemSshCommand(http, "db", 5432, 15000);
        assertTrue(hcmd.stream().anyMatch(a -> a.startsWith("ProxyCommand=nc -X connect -x proxy.local:3128")), hcmd::toString);
    }
}
