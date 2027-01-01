package net.thevpc.dbclient.core.config;

import net.thevpc.nuts.Nuts;
import net.thevpc.nuts.security.NSecureString;
import net.thevpc.nuts.security.NSecureToken;
import net.thevpc.nuts.security.NSecurityManager;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.EnumSet;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Secret storage for saved connection credentials. New values are stored through Nuts
 * {@link NSecurityManager}: when an OS keychain authentication agent is available it stores the
 * secret in the native OS keychain (KWallet, libsecret/secret-tool, macOS Keychain, Windows DPAPI),
 * otherwise Nuts falls back to its encrypted default agent. The config only keeps the opaque
 * {@link NSecureToken} handle.
 *
 * <p>Legacy {@code enc:v1:...} AES-GCM values created by older dbclient builds remain readable.</p>
 */
final class DbSecretStore {
    private static final String NUTS_PREFIX = "nuts:v1:";
    private static final String LEGACY_AES_PREFIX = "enc:v1:";
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Map<Path, SecretKey> LEGACY_KEYS = new ConcurrentHashMap<>();
    private static final SecretKey EPHEMERAL = randomKey();
    private static final int IV_LEN = 12;
    private static final int TAG_BITS = 128;

    private DbSecretStore() {
    }

    static String encrypt(Path legacyKeyFile, String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        Nuts.require();
        NSecurityManager security = NSecurityManager.of();
        try {
            try (NSecureString secret = NSecureString.ofUnsecure(value)) {
                NSecureToken token = security.addSecret(secret);
                return NUTS_PREFIX + token;
            }
        } catch (Throwable first) {
            // keychain may be locked/unavailable: fall back explicitly to Nuts' encrypted default agent
            try (NSecureString secret = NSecureString.ofUnsecure(value)) {
                NSecureToken token = security.addSecret(secret, "default#2");
                return NUTS_PREFIX + token;
            } catch (Throwable second) {
                // last-resort legacy local encryption if Nuts workspace itself is unavailable
                return legacyEncrypt(legacyKeyFor(legacyKeyFile), value);
            }
        }
    }

    static String decrypt(Path legacyKeyFile, String stored) {
        if (stored == null || stored.isEmpty()) {
            return "";
        }
        if (stored.startsWith(NUTS_PREFIX)) {
            try {
                Nuts.require();
                NSecureToken token = NSecureToken.parse(stored.substring(NUTS_PREFIX.length()));
                final String[] result = new String[1];
                NSecurityManager.of().callWithSecret(token, (id, secret, env) -> {
                    result[0] = secret.callWithContent(chars -> new String(chars));
                    return null;
                });
                return result[0] == null ? "" : result[0];
            } catch (Throwable e) {
                return "";
            }
        }
        if (stored.startsWith(LEGACY_AES_PREFIX)) {
            return legacyDecrypt(legacyKeyFor(legacyKeyFile), stored);
        }
        // ancient legacy base64-only values
        try {
            return new String(Base64.getDecoder().decode(stored), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return stored;
        }
    }

    private static SecretKey legacyKeyFor(Path keyFile) {
        if (keyFile == null) {
            return EPHEMERAL;
        }
        return LEGACY_KEYS.computeIfAbsent(keyFile.toAbsolutePath().normalize(), DbSecretStore::loadOrCreateLegacyKey);
    }

    private static SecretKey loadOrCreateLegacyKey(Path path) {
        try {
            if (Files.isRegularFile(path)) {
                byte[] bytes = Files.readAllBytes(path);
                if (bytes.length == 32) {
                    return new SecretKeySpec(bytes, "AES");
                }
            }
            SecretKey key = randomKey();
            if (path.getParent() != null) {
                Files.createDirectories(path.getParent());
            }
            Files.write(path, key.getEncoded());
            try {
                Files.setPosixFilePermissions(path, EnumSet.of(
                        PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE));
            } catch (UnsupportedOperationException | IOException ignored) {
            }
            return key;
        } catch (IOException e) {
            return EPHEMERAL;
        }
    }

    private static SecretKey randomKey() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return new SecretKeySpec(bytes, "AES");
    }

    private static String legacyEncrypt(SecretKey key, String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        try {
            byte[] iv = new byte[IV_LEN];
            RANDOM.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] encrypted = cipher.doFinal(value.getBytes(StandardCharsets.UTF_8));
            byte[] combined = new byte[iv.length + encrypted.length];
            System.arraycopy(iv, 0, combined, 0, iv.length);
            System.arraycopy(encrypted, 0, combined, iv.length, encrypted.length);
            return LEGACY_AES_PREFIX + Base64.getEncoder().encodeToString(combined);
        } catch (Exception e) {
            return Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static String legacyDecrypt(SecretKey key, String stored) {
        try {
            byte[] combined = Base64.getDecoder().decode(stored.substring(LEGACY_AES_PREFIX.length()));
            if (combined.length <= IV_LEN) {
                return "";
            }
            byte[] iv = new byte[IV_LEN];
            System.arraycopy(combined, 0, iv, 0, IV_LEN);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] plain = cipher.doFinal(combined, IV_LEN, combined.length - IV_LEN);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }
}
