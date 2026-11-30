package org.estafette.facebook;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.util.Base64;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.encrypt.Encryptors;
import org.springframework.security.crypto.encrypt.TextEncryptor;
import org.springframework.stereotype.Component;

/**
 * Encrypts the Facebook Page token before storing it in the database (AES-256-GCM, key derived with PBKDF2,
 * random IV: {@link Encryptors#delux}).
 * <p>
 * The key comes from {@code estafette.secret-key} ({@code ESTAFETTE_SECRET_KEY} variable) or, failing that, from the
 * {@code estafette.secret-key-file} file ({@code ./config/secret.key}), created on first startup. This file is
 * deliberately outside {@code data/}: a copy of the database alone is not enough to publish to the Page.
 */
@Component
public class TokenCipher {

    private static final Logger log = LoggerFactory.getLogger(TokenCipher.class);

    /** Prefix of encrypted values (to recognize an old plain-text token). */
    static final String PREFIX = "enc:v1:";
    /** Fixed salt: the key is specific to each installation, the salt does not need to be secret. */
    private static final String SALT = "6573746166657474652d66622d746f6b656e"; // "estafette-fb-token"
    private static final int MIN_KEY_LENGTH = 16;

    private final TextEncryptor encryptor;

    public TokenCipher(@Value("${estafette.secret-key:}") String secretKey,
                       @Value("${estafette.secret-key-file:./config/secret.key}") Path keyFile) {
        this.encryptor = Encryptors.delux(resolveKey(secretKey, keyFile), SALT);
    }

    public static boolean isEncrypted(String value) {
        return value != null && value.startsWith(PREFIX);
    }

    public String encrypt(String plain) {
        return PREFIX + encryptor.encrypt(plain);
    }

    /**
     * @return the plain-text token; unchanged if it was not encrypted (earlier version);
     *         {@code null} if it cannot be decrypted (key changed or lost)
     */
    public String decrypt(String stored) {
        if (stored == null || !isEncrypted(stored)) {
            return stored;
        }
        try {
            return encryptor.decrypt(stored.substring(PREFIX.length()));
        } catch (RuntimeException e) {
            log.error("Unreadable Facebook token: the encryption key (ESTAFETTE_SECRET_KEY or config/secret.key) "
                + "has changed or was lost. Reconnect the Page from the Facebook menu.");
            return null;
        }
    }

    private static String resolveKey(String secretKey, Path keyFile) {
        if (secretKey != null && !secretKey.isBlank()) {
            if (secretKey.strip().length() < MIN_KEY_LENGTH) {
                throw new IllegalStateException("estafette.secret-key (ESTAFETTE_SECRET_KEY) doit faire au moins "
                    + MIN_KEY_LENGTH + " caractères.");
            }
            return secretKey.strip();
        }
        try {
            if (Files.exists(keyFile)) {
                return Files.readString(keyFile, StandardCharsets.UTF_8).strip();
            }
            byte[] random = new byte[32];
            new SecureRandom().nextBytes(random);
            String key = Base64.getEncoder().encodeToString(random);
            Path dir = keyFile.toAbsolutePath().getParent();
            Files.createDirectories(dir);
            Files.writeString(keyFile, key + System.lineSeparator(), StandardCharsets.UTF_8);
            try {
                Files.setPosixFilePermissions(keyFile, PosixFilePermissions.fromString("rw-------"));
            } catch (UnsupportedOperationException | IOException ignored) {
                // Windows: no POSIX permissions
            }
            log.warn("Encryption key generated in {}. Back it up SEPARATELY from the data/ folder: "
                + "without it, the Facebook Page will have to be reconnected.", keyFile.toAbsolutePath());
            return key;
        } catch (IOException e) {
            throw new UncheckedIOException("Impossible de lire ou créer la clé de chiffrement " + keyFile, e);
        }
    }
}
