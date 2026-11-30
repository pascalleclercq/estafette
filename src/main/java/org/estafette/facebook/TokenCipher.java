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
 * Chiffre le jeton de la page Facebook avant de l'enregistrer en base (AES-256-GCM, clé dérivée par PBKDF2,
 * IV aléatoire : {@link Encryptors#delux}).
 * <p>
 * La clé vient de {@code estafette.secret-key} (variable {@code ESTAFETTE_SECRET_KEY}) ou, à défaut, du fichier
 * {@code estafette.secret-key-file} ({@code ./config/secret.key}), créé au premier démarrage. Ce fichier est
 * volontairement hors de {@code data/} : une copie de la base seule ne suffit pas à publier sur la page.
 */
@Component
public class TokenCipher {

    private static final Logger log = LoggerFactory.getLogger(TokenCipher.class);

    /** Préfixe des valeurs chiffrées (permet de reconnaître un ancien jeton en clair). */
    static final String PREFIX = "enc:v1:";
    /** Sel fixe : la clé est propre à chaque installation, le sel n'a pas besoin d'être secret. */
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
     * @return le jeton en clair ; tel quel s'il n'était pas chiffré (ancienne version) ;
     *         {@code null} s'il ne peut pas être déchiffré (clé changée ou perdue)
     */
    public String decrypt(String stored) {
        if (stored == null || !isEncrypted(stored)) {
            return stored;
        }
        try {
            return encryptor.decrypt(stored.substring(PREFIX.length()));
        } catch (RuntimeException e) {
            log.error("Jeton Facebook illisible : la clé de chiffrement (ESTAFETTE_SECRET_KEY ou config/secret.key) "
                + "a changé ou a été perdue. Reconnectez la page depuis le menu Facebook.");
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
                // Windows : pas de permissions POSIX
            }
            log.warn("Clé de chiffrement générée dans {}. Sauvegardez-la À PART du dossier data/ : "
                + "sans elle, il faudra reconnecter la page Facebook.", keyFile.toAbsolutePath());
            return key;
        } catch (IOException e) {
            throw new UncheckedIOException("Impossible de lire ou créer la clé de chiffrement " + keyFile, e);
        }
    }
}
