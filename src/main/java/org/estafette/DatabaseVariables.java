package org.estafette;

import java.util.HashMap;
import java.util.Map;

import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * Base PostgreSQL décrite par des variables d'environnement (hébergement Koyeb, conteneur…) :
 * <pre>
 *   DB_HOST, DB_NAME, DB_USER, DB_PASSWORD      obligatoires
 *   DB_PORT (5432 par défaut), DB_SSLMODE ("verify-full" par défaut)
 * </pre>
 * {@code verify-full} chiffre la connexion ET vérifie le certificat du serveur (autorité reconnue et nom d'hôte),
 * avec les autorités de certification de Java : un intermédiaire ne peut pas se faire passer pour la base.
 * {@code DB_SSLMODE=require} chiffre sans vérifier, pour une base dont le certificat est auto-signé.
 * Active <b>seulement si DB_HOST est défini</b> : sur un poste de développement sans ces variables,
 * Estafette garde sa base H2 locale ({@code application.properties}). Ces réglages passent devant les fichiers
 * de configuration.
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
     * Paramètres SSL de l'URL JDBC. Pour {@code verify-ca} / {@code verify-full}, pgjdbc cherche par défaut un
     * fichier {@code root.crt} (absent dans un conteneur) : on lui fait utiliser les autorités de Java
     * ({@code DefaultJavaSSLFactory}), qui reconnaissent les certificats publics comme ceux de Neon.
     */
    static String sslParameters(String sslMode) {
        String mode = sslMode.strip();
        String params = "sslmode=" + mode;
        if (mode.startsWith("verify-")) {
            params += "&sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory";
        }
        return params;
    }

    /** Un mot de passe vide ou une référence de secret non résolue donnent sinon une erreur Hibernate obscure. */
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
        // petite application : peu de connexions (les offres gratuites en limitent le nombre)
        props.put("spring.datasource.hikari.maximum-pool-size", "5");
        // bases « serverless » (Koyeb, Neon) : aucune connexion gardée ouverte ni « pinguée » quand l'application
        // est inactive, sinon la base ne se met jamais en veille et consomme du temps de calcul en continu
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
