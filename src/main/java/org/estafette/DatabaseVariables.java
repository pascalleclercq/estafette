package org.estafette;

import java.util.HashMap;
import java.util.Map;

import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * PostgreSQL database described by environment variables (Koyeb hosting, containers…):
 * <pre>
 *   DB_HOST, DB_NAME, DB_USER, DB_PASSWORD      required
 *   DB_PORT (5432 by default), DB_SSLMODE ("verify-full" by default)
 * </pre>
 * {@code verify-full} encrypts the connection AND verifies the server certificate (trusted authority and host name)
 * against Java's certificate authorities: a man in the middle cannot impersonate the database.
 * {@code DB_SSLMODE=require} encrypts without verifying, for a database with a self-signed certificate.
 * Active <b>only when DB_HOST is set</b>: on a development machine without these variables,
 * Estafette keeps its local H2 database ({@code application.properties}). These settings take precedence over
 * the configuration files.
 */
public class DatabaseVariables implements EnvironmentPostProcessor {

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment env, SpringApplication application) {
        String host = env.getProperty("DB_HOST");
        if (host == null || host.isBlank()) {
            return;
        }
        env.getPropertySources().addFirst(new MapPropertySource("database-variables", toSpring(
            host, env.getProperty("DB_PORT"), require(env, "DB_NAME"), require(env, "DB_USER"),
            password(env), env.getProperty("DB_SSLMODE", DEFAULT_SSL_MODE))));
    }

    static final String DEFAULT_SSL_MODE = "verify-full";

    /**
     * SSL parameters of the JDBC URL. For {@code verify-ca} / {@code verify-full}, pgjdbc looks for a
     * {@code root.crt} file by default (missing in a container): we make it use Java's certificate authorities
     * ({@code DefaultJavaSSLFactory}) instead, which trust public certificates such as Neon's.
     */
    static String sslParameters(String sslMode) {
        String mode = sslMode.strip();
        String params = "sslmode=" + mode;
        if (mode.startsWith("verify-")) {
            params += "&sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory";
        }
        return params;
    }

    /** Otherwise, an empty password or an unresolved secret reference gives an obscure Hibernate error. */
    static String password(ConfigurableEnvironment env) {
        String value = env.getProperty("DB_PASSWORD");
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("DB_HOST est défini mais DB_PASSWORD est absent ou vide : vérifiez que la "
                + "variable est bien transmise au service (sur Koyeb : DB_PASSWORD={{secret.NOM_DU_SECRET}}).");
        }
        String v = value.strip();
        if (v.startsWith("@") || v.startsWith("{{") || v.startsWith("${")) {
            throw new IllegalStateException("DB_PASSWORD contient « " + (v.length() > 3 ? v.substring(0, 3) + "…" : v)
                + " » : la référence au secret n'a pas été remplacée par l'hébergeur (syntaxe Koyeb actuelle : "
                + "{{secret.NOM_DU_SECRET}}).");
        }
        return value;
    }

    static Map<String, Object> toSpring(String host, String port, String name, String user, String password, String sslMode) {
        String hostPort = host.strip() + (port == null || port.isBlank() ? "" : ":" + port.strip());
        Map<String, Object> props = new HashMap<>();
        props.put("spring.datasource.url", "jdbc:postgresql://" + hostPort + "/" + name.strip() + "?" + sslParameters(sslMode));
        props.put("spring.datasource.username", user.strip());
        props.put("spring.datasource.password", password);
        // small application: few connections (free plans limit their number)
        props.put("spring.datasource.hikari.maximum-pool-size", "5");
        // "serverless" databases (Koyeb, Neon): no connection kept open or kept alive while the application is idle,
        // otherwise the database never scales to zero and keeps consuming compute time
        props.put("spring.datasource.hikari.minimum-idle", "0");
        props.put("spring.datasource.hikari.idle-timeout", "60000");
        props.put("spring.datasource.hikari.keepalive-time", "0");
        return props;
    }

    private static String require(ConfigurableEnvironment env, String name) {
        String value = env.getProperty(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("DB_HOST est défini mais " + name + " manque : définissez DB_HOST, DB_NAME, "
                + "DB_USER et DB_PASSWORD (ou aucune de ces variables pour la base H2 locale).");
        }
        return value;
    }
}
