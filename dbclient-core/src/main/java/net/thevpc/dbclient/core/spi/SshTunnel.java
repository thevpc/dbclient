package net.thevpc.dbclient.core.spi;

import com.jcraft.jsch.JSch;
import com.jcraft.jsch.Session;
import net.thevpc.dbclient.core.model.DbConnectionInfo;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Local port-forwarding SSH tunnel. Key-only/passwordless setups use the system OpenSSH
 * {@code ssh} client so ~/.ssh/config, keys, ssh-agent, hardware keys, ed25519 and ProxyJump
 * all work exactly as they do from the terminal. Password-authenticated tunnels use JSch
 * when no system ssh binary is available (or when an explicit SSH password is configured).
 */
public final class SshTunnel implements AutoCloseable {
    private static final Pattern TARGET = Pattern.compile("(://|@)([^/:;?&,()]+)(?::(\\d+))?");
    private final Session session;
    private final Process process;
    private final StringBuffer processOutput;
    private final int localPort;
    private final String rewrittenUrl;

    private SshTunnel(Session session, Process process, StringBuffer processOutput, int localPort, String rewrittenUrl) {
        this.session = session;
        this.process = process;
        this.processOutput = processOutput;
        this.localPort = localPort;
        this.rewrittenUrl = rewrittenUrl;
    }

    public int localPort() {
        return localPort;
    }

    public String rewrittenUrl() {
        return rewrittenUrl;
    }

    public static SshTunnel open(DbConnectionInfo info, int defaultRemotePort) throws SQLException {
        if (info == null || !info.sshEnabled()) {
            return null;
        }
        Matcher m = TARGET.matcher(info.url());
        if (!m.find()) {
            throw new SQLException("Cannot locate remote host in JDBC URL for SSH tunnel: " + info.url());
        }
        String sep = m.group(1);
        String remoteHost = m.group(2);
        int remotePort = m.group(3) == null ? defaultRemotePort : Integer.parseInt(m.group(3));
        if (remotePort <= 0) {
            remotePort = 5432;
        }
        int wantedLocalPort = info.sshLocalPort() > 0 ? info.sshLocalPort() : freePort();
        boolean usePassword = info.sshPassword() != null && !info.sshPassword().isEmpty();
        if (!usePassword && systemSshAvailable()) {
            return openWithSystemSsh(info, m, sep, remoteHost, remotePort, wantedLocalPort);
        }
        return openWithJsch(info, m, sep, remoteHost, remotePort, wantedLocalPort);
    }

    private static SshTunnel openWithSystemSsh(DbConnectionInfo info, Matcher m, String sep,
                                               String remoteHost, int remotePort, int localPort) throws SQLException {
        List<String> cmd = buildSystemSshCommand(info, remoteHost, remotePort, localPort);
        ProcessBuilder pb = new ProcessBuilder(cmd);
        StringBuffer output = new StringBuffer();
        Process process;
        try {
            process = pb.start();
        } catch (IOException e) {
            throw new SQLException("Cannot launch system ssh: " + e.getMessage(), e);
        }
        Thread reader = new Thread(() -> {
            try (BufferedReader r = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) {
                    synchronized (output) {
                        if (output.length() > 4000) {
                            output.setLength(0);
                        }
                        output.append(line).append('\n');
                    }
                }
            } catch (IOException ignored) {
            }
        }, "dbclient-ssh-log");
        reader.setDaemon(true);
        reader.start();
        long timeoutMs = (info.loginTimeoutSeconds() > 0 ? info.loginTimeoutSeconds() : 15) * 1000L;
        long deadline = System.currentTimeMillis() + timeoutMs;
        boolean ready = false;
        while (System.currentTimeMillis() < deadline) {
            if (!process.isAlive()) {
                break;
            }
            if (waitPort(localPort)) {
                ready = true;
                break;
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        if (!ready) {
            process.destroyForcibly();
            String msg;
            synchronized (output) {
                msg = output.toString().trim();
            }
            throw new SQLException("SSH tunnel failed"
                    + (msg.isEmpty() ? "" : ": " + msg));
        }
        String replacement = sep + "127.0.0.1:" + localPort;
        String rewritten = info.url().substring(0, m.start()) + replacement + info.url().substring(m.end());
        return new SshTunnel(null, process, output, localPort, rewritten);
    }

    /** Builds the OpenSSH command; package-visible for tests. */
    static List<String> buildSystemSshCommand(DbConnectionInfo info, String remoteHost, int remotePort, int localPort) {
        List<String> cmd = new ArrayList<>();
        cmd.add("ssh");
        cmd.add("-N");
        cmd.add("-o");
        cmd.add("ExitOnForwardFailure=yes");
        cmd.add("-o");
        cmd.add("BatchMode=yes");
        cmd.add("-o");
        cmd.add("ServerAliveInterval=30");
        cmd.add("-o");
        cmd.add("ServerAliveCountMax=3");
        if (info.sshPort() > 0 && info.sshPort() != 22) {
            cmd.add("-p");
            cmd.add(Integer.toString(info.sshPort()));
        }
        if (info.sshKeyPath() != null && !info.sshKeyPath().isBlank()) {
            cmd.add("-i");
            cmd.add(expandPath(info.sshKeyPath()));
        }
        String extra = info.extraProperties();
        boolean hasExplicitProxyCommand = false;
        if (extra != null && !extra.isBlank()) {
            for (String entry : extra.split("[;\\n]+")) {
                String e = entry.trim();
                int eq = e.indexOf('=');
                if (eq <= 0) {
                    continue;
                }
                String key = e.substring(0, eq).trim();
                String val = e.substring(eq + 1).trim();
                if (key.equalsIgnoreCase("ssh.jump")) {
                    cmd.add("-J");
                    cmd.add(val);
                } else if (key.equalsIgnoreCase("ssh.proxyCommand") || key.equalsIgnoreCase("ssh.proxy")) {
                    cmd.add("-o");
                    cmd.add("ProxyCommand=" + val);
                    hasExplicitProxyCommand = true;
                } else if (key.toLowerCase(java.util.Locale.ROOT).startsWith("ssh.option.")) {
                    cmd.add("-o");
                    cmd.add(key.substring("ssh.option.".length()) + "=" + val);
                }
            }
        }
        if (!hasExplicitProxyCommand) {
            String proxyCommand = net.thevpc.dbclient.core.config.DbProxyConfig.parse(extra).openSshProxyCommand();
            if (proxyCommand != null) {
                cmd.add("-o");
                cmd.add("ProxyCommand=" + proxyCommand);
            }
        }
        cmd.add("-L");
        String bindHost = info.sshLocalPort() > 0 ? "127.0.0.1" : "127.0.0.1";
        cmd.add(bindHost + ":" + localPort + ":" + remoteHost + ":" + remotePort);
        String target = info.sshHost();
        if (info.sshUser() != null && !info.sshUser().isBlank() && !target.contains("@")) {
            target = info.sshUser() + "@" + target;
        }
        cmd.add(target);
        return cmd;
    }

    private static SshTunnel openWithJsch(DbConnectionInfo info, Matcher m, String sep,
                                          String remoteHost, int remotePort, int localPort) throws SQLException {
        Session s = null;
        try {
            JSch jsch = new JSch();
            String keyPath = expandPath(info.sshKeyPath());
            if (keyPath != null && !keyPath.isBlank()) {
                String pass = info.sshKeyPassphrase();
                if (pass == null || pass.isEmpty()) {
                    jsch.addIdentity(keyPath);
                } else {
                    jsch.addIdentity(keyPath, pass);
                }
            } else if (info.sshPassword() == null || info.sshPassword().isEmpty()) {
                for (String name : new String[]{"id_rsa", "id_ecdsa", "id_dsa"}) {
                    java.io.File f = new java.io.File(System.getProperty("user.home", "."), ".ssh/" + name);
                    if (f.isFile()) {
                        try {
                            jsch.addIdentity(f.getAbsolutePath());
                        } catch (Exception ignored) {
                        }
                    }
                }
            }
            net.thevpc.dbclient.core.config.DbProxyConfig proxy =
                    net.thevpc.dbclient.core.config.DbProxyConfig.parse(info.extraProperties());
            if (proxy.enabled()) {
                s = jsch.getSession(info.sshUser(), info.sshHost(), info.sshPort() <= 0 ? 22 : info.sshPort());
                if (proxy.isSocks()) {
                    s.setProxy(new com.jcraft.jsch.ProxySOCKS5(proxy.host(), proxy.port()));
                } else {
                    s.setProxy(new com.jcraft.jsch.ProxyHTTP(proxy.host(), proxy.port()));
                }
            } else {
                s = jsch.getSession(info.sshUser(), info.sshHost(), info.sshPort() <= 0 ? 22 : info.sshPort());
            }
            if (info.sshPassword() != null && !info.sshPassword().isEmpty()) {
                s.setPassword(info.sshPassword());
            }
            Properties cfg = new Properties();
            cfg.put("StrictHostKeyChecking", "no");
            cfg.put("PreferredAuthentications", "publickey,password,keyboard-interactive");
            s.setConfig(cfg);
            s.connect(info.loginTimeoutSeconds() > 0 ? info.loginTimeoutSeconds() * 1000 : 15_000);
            int bound = s.setPortForwardingL("127.0.0.1", localPort, remoteHost, remotePort);
            String replacement = sep + "127.0.0.1:" + bound;
            String rewritten = info.url().substring(0, m.start()) + replacement + info.url().substring(m.end());
            return new SshTunnel(s, null, null, bound, rewritten);
        } catch (Exception e) {
            if (s != null) {
                try {
                    s.disconnect();
                } catch (Exception ignored) {
                }
            }
            throw new SQLException("SSH tunnel failed: " + e.getMessage(), e);
        }
    }

    private static boolean systemSshAvailable() {
        String path = System.getenv("PATH");
        if (path == null) {
            return false;
        }
        boolean windows = System.getProperty("os.name", "").toLowerCase().contains("win");
        String name = windows ? "ssh.exe" : "ssh";
        for (String dir : path.split(java.io.File.pathSeparator)) {
            if (new java.io.File(dir, name).canExecute()) {
                return true;
            }
        }
        return false;
    }

    private static int freePort() throws SQLException {
        try (ServerSocket ss = new ServerSocket(0)) {
            ss.setReuseAddress(true);
            return ss.getLocalPort();
        } catch (IOException e) {
            throw new SQLException("Cannot allocate local port for SSH tunnel", e);
        }
    }

    private static boolean waitPort(int port) {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress("127.0.0.1", port), 200);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private static String expandPath(String path) {
        if (path == null || path.isBlank()) {
            return path;
        }
        String p = path.trim();
        if (p.equals("~")) {
            return System.getProperty("user.home", ".");
        }
        if (p.startsWith("~/") || p.startsWith("~\\")) {
            return System.getProperty("user.home", ".") + p.substring(1);
        }
        return p;
    }

    @Override
    public void close() {
        if (session != null) {
            try {
                session.disconnect();
            } catch (Exception ignored) {
            }
        }
        if (process != null) {
            try {
                process.destroy();
                if (!process.waitFor(1, TimeUnit.SECONDS)) {
                    process.destroyForcibly();
                }
            } catch (Exception ignored) {
                process.destroyForcibly();
            }
        }
    }
}
