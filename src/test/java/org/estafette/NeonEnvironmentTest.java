package org.estafette;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class NeonEnvironmentTest {

    @Test
    void translatesNeonUrlToJdbc() {
        Map<String, Object> p = NeonEnvironment.toSpring(
            "postgresql://neondb_owner:np%40ss:w0rd@ep-x-pooler.c-10.eu-central-1.aws.neon.tech/neondb?channel_binding=require&sslmode=require");
        assertThat(p.get("spring.datasource.url"))
            .isEqualTo("jdbc:postgresql://ep-x-pooler.c-10.eu-central-1.aws.neon.tech/neondb"
                + "?sslmode=verify-full&sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory");
        assertThat(p.get("spring.datasource.username")).isEqualTo("neondb_owner");
        assertThat(p.get("spring.datasource.password")).isEqualTo("np@ss:w0rd");   // décodé, « : » conservé
        assertThat(p).containsEntry("spring.datasource.hikari.maximum-pool-size", "5");
    }

    @Test
    void keepsExplicitPort() {
        assertThat(NeonEnvironment.toSpring("postgres://u:p@localhost:5433/db").get("spring.datasource.url"))
            .isEqualTo("jdbc:postgresql://localhost:5433/db?sslmode=verify-full&sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory");
    }

    @Test
    void refusesUrlWithoutCredentials() {
        assertThatThrownBy(() -> NeonEnvironment.toSpring("postgresql://host/db")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void parsesDotEnvFiles() {
        Map<String, String> v = NeonEnvironment.parse(List.of(
            "# commentaire", "", "DATABASE_URL=\"postgresql://a:b@h/d\"", "NEON_BRANCH=production", "export X='y'"));
        assertThat(v).containsEntry("DATABASE_URL", "postgresql://a:b@h/d")
            .containsEntry("NEON_BRANCH", "production").containsEntry("X", "y");
    }
}
