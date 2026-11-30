package org.estafette.facebook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TokenCipherTest {

    @TempDir Path dir;

    private TokenCipher withKey(String key) {
        return new TokenCipher(key, dir.resolve("inutilise.key"));
    }

    @Test
    void roundTripWithRandomIv() {
        TokenCipher cipher = withKey("une-cle-assez-longue-123");
        String a = cipher.encrypt("EAAGjetonDePage");
        String b = cipher.encrypt("EAAGjetonDePage");
        assertThat(a).startsWith("enc:v1:").doesNotContain("EAAG").isNotEqualTo(b); // IV aléatoire
        assertThat(cipher.decrypt(a)).isEqualTo("EAAGjetonDePage");
        assertThat(cipher.decrypt(b)).isEqualTo("EAAGjetonDePage");
    }

    @Test
    void legacyPlainTokenIsReturnedAsIs() {
        assertThat(withKey("une-cle-assez-longue-123").decrypt("EAAGancienJetonEnClair")).isEqualTo("EAAGancienJetonEnClair");
    }

    @Test
    void wrongKeyGivesNullInsteadOfCrashing() {
        String encrypted = withKey("une-cle-assez-longue-123").encrypt("EAAGjeton");
        assertThat(withKey("une-autre-cle-tres-longue").decrypt(encrypted)).isNull();
        assertThat(withKey("une-cle-assez-longue-123").decrypt("enc:v1:pas-du-tout-chiffre")).isNull();
    }

    @Test
    void tooShortKeyIsRefused() {
        assertThatThrownBy(() -> withKey("court")).isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("16 caractères");
    }

    @Test
    void keyFileIsGeneratedOnceThenReused() throws Exception {
        Path file = dir.resolve("config/secret.key");
        TokenCipher first = new TokenCipher("", file);
        assertThat(file).exists();
        String key = Files.readString(file).strip();
        assertThat(key).hasSizeGreaterThanOrEqualTo(40);

        String encrypted = first.encrypt("EAAGjeton");
        TokenCipher afterRestart = new TokenCipher(null, file);
        assertThat(Files.readString(file).strip()).isEqualTo(key);           // pas régénérée
        assertThat(afterRestart.decrypt(encrypted)).isEqualTo("EAAGjeton");
    }
}
