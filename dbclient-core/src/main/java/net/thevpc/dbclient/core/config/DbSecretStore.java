package net.thevpc.dbclient.core.config;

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
 * Local AES-GCM secret storage for saved connection passwords. The key is generated once and
 * kept in a user-only readable file beside the preferences file. Values are stored as
 * {@code enc:v1:<base64(iv || ciphertext)>}.
 */
final class DbSecretStore {
    private static final String PREFIX = "enc:v1:";
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Map<Path, SecretKey> KEYS = new ConcurrentHashMap<>();
    private static final SecretKey EPHEMERAL = randomKey();
    private static final int IV_LEN = 12;
    private static final int TAG_BITS = 128;

    private DbSecretStore() {
    }

    static SecretKey keyFor(Path keyFile) {
        if (keyFile == null) {
            return EPHEMERAL;
        }
        return KEYS.computeIfAbsent(keyFile.toAbsolutePath().normalize(), DbSecretStore::loadOrCreate);
    }

    private static SecretKey loadOrCreate(Path path) {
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

    static String encrypt(SecretKey key, String value) {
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
            return PREFIX + Base64.getEncoder().encodeToString(combined);
        } catch (Exception e) {
            return Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8));
        }
    }

    static String decrypt(SecretKey key, String stored) {
        if (stored == null || stored.isEmpty()) {
            return "";
        }
        if (!stored.startsWith(PREFIX)) {
            // backward compatibility with legacy base64-only values
            try {
                return new String(Base64.getDecoder().decode(stored), StandardCharsets.UTF_8);
            } catch (IllegalArgumentException e) {
                return stored;
            }
        }
        try {
            byte[] combined = Base64.getDecoder().decode(stored.substring(PREFIX.length()));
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
