package org.estafette;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class DatabaseVariablesTest {

    private final DatabaseVariables processor = new DatabaseVariables();

    @Test
    void withoutDbHostTheLocalH2DatabaseIsKept() {
        MockEnvironment env = new MockEnvironment().withProperty("spring.datasource.url", "jdbc:h2:file:./data/estafette");
        processor.postProcessEnvironment(env, null);
        assertThat(env.getProperty("spring.datasource.url")).isEqualTo("jdbc:h2:file:./data/estafette");
    }

    @Test
    void dbVariablesSwitchToPostgresWithSsl() {
        MockEnvironment env = new MockEnvironment()
            .withProperty("spring.datasource.url", "jdbc:h2:file:./data/estafette")
            .withProperty("DB_HOST", "ep-xyz.eu-central-1.pg.koyeb.app")
            .withProperty("DB_NAME", "koyebdb")
            .withProperty("DB_USER", "koyeb-adm")
            .withProperty("DB_PASSWORD", "secret");
        processor.postProcessEnvironment(env, null);
        assertThat(env.getProperty("spring.datasource.url"))
            .isEqualTo("jdbc:postgresql://ep-xyz.eu-central-1.pg.koyeb.app/koyebdb"
                + "?sslmode=verify-full&sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory");
        assertThat(env.getProperty("spring.datasource.username")).isEqualTo("koyeb-adm");
        assertThat(env.getProperty("spring.datasource.password")).isEqualTo("secret");
    }

    @Test
    void portAndSslModeCanBeOverridden() {
        MockEnvironment env = new MockEnvironment()
            .withProperty("DB_HOST", "localhost").withProperty("DB_PORT", "5433")
            .withProperty("DB_NAME", "estafette").withProperty("DB_USER", "estafette")
            .withProperty("DB_PASSWORD", "x").withProperty("DB_SSLMODE", "disable");
        processor.postProcessEnvironment(env, null);
        assertThat(env.getProperty("spring.datasource.url")).isEqualTo("jdbc:postgresql://localhost:5433/estafette?sslmode=disable");
    }

    @Test
    void requireEncryptsWithoutCertificateCheckAndVerifyCaUsesJavaTrustStore() {
        assertThat(DatabaseVariables.sslParameters("require")).isEqualTo("sslmode=require");
        assertThat(DatabaseVariables.sslParameters(" verify-ca "))
            .isEqualTo("sslmode=verify-ca&sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory");
    }

    @Test
    void missingOrUnresolvedPasswordGivesAClearError() {
        MockEnvironment missing = new MockEnvironment().withProperty("DB_HOST", "h").withProperty("DB_NAME", "d")
            .withProperty("DB_USER", "u");
        assertThatThrownBy(() -> processor.postProcessEnvironment(missing, null))
            .isInstanceOf(IllegalStateException.class).hasMessageContaining("DB_PASSWORD est absent ou vide");
        for (String unresolved : new String[] {"@DB_PASSWORD", "{{secret.DB_PASSWORD}}"}) {
            MockEnvironment env = new MockEnvironment().withProperty("DB_HOST", "h").withProperty("DB_NAME", "d")
                .withProperty("DB_USER", "u").withProperty("DB_PASSWORD", unresolved);
            assertThatThrownBy(() -> processor.postProcessEnvironment(env, null))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("pas été remplacée")
                .hasMessageNotContaining("DB_PASSWORD}");   // le message ne recopie pas la valeur entière
        }
    }

    @Test
    void incompleteVariablesGiveAClearError() {
        MockEnvironment env = new MockEnvironment().withProperty("DB_HOST", "localhost").withProperty("DB_USER", "x");
        assertThatThrownBy(() -> processor.postProcessEnvironment(env, null))
            .isInstanceOf(IllegalStateException.class).hasMessageContaining("DB_NAME manque");
    }
}
