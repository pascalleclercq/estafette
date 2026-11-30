package org.estafette;

import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * Profil {@code neon} : branche Estafette sur une base Neon (Lakebase Postgres) à partir des variables que
 * fournit Neon ({@code neon deploy} / {@code neon env pull}) :
 * <ul>
 *   <li>{@code DATABASE_URL} : connexion <b>poolée</b> (PgBouncer), recommandée par Neon pour le trafic de l'application ;</li>
 *   <li>{@code DATABASE_URL_UNPOOLED} : connexion <b>directe</b>, recommandée pour les opérations lourdes
 *       (copie de base : {@code estafette.neon.direct=true}).</li>
 * </ul>
 * Les variables sont lues dans l'environnement ou, à défaut, dans le fichier {@code .env.local} (ou {@code .env})
 * du dossier courant. Elles sont au format {@code postgresql://utilisateur:motdepasse@hôte/base?…}, que l'on traduit
 * en configuration JDBC. Ces réglages passent devant {@code config/application.yml}.
 */
public class NeonEnvironment implements EnvironmentPostProcessor {

    static final String PROFILE = "neon";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment env, SpringApplication application) {
        if (!Arrays.asList(env.getActiveProfiles()).contains(PROFILE)) {
            return;
        }
        Map<String, String> dotEnv = readDotEnv();
        boolean direct = Boolean.parseBoolean(env.getProperty("estafette.neon.direct", "false"));
        String key = direct ? "DATABASE_URL_UNPOOLED" : "DATABASE_URL";
        String url = env.getProperty(key, dotEnv.get(key));
        if (url == null || url.isBlank()) {
            throw new IllegalStateException("Profil neon : la variable " + key
                + " est absente (ni dans l'environnement, ni dans .env.local). Lancez « neon env pull ».");
        }
        env.getPropertySources().addFirst(new MapPropertySource("neon", toSpring(url)));
    }

    /** {@code postgresql://user:pass@host[:port]/db?…} → propriétés {@code spring.datasource.*}. */
    static Map<String, Object> toSpring(String databaseUrl) {
        URI uri = URI.create(databaseUrl.strip());
        String userInfo = uri.getRawUserInfo();
        if (userInfo == null || !userInfo.contains(":")) {
            throw new IllegalStateException("Profil neon : identifiants absents de l'URL de la base");
        }
        String user = URLDecoder.decode(userInfo.substring(0, userInfo.indexOf(':')), StandardCharsets.UTF_8);
        String password = URLDecoder.decode(userInfo.substring(userInfo.indexOf(':') + 1), StandardCharsets.UTF_8);
        String port = uri.getPort() > 0 ? ":" + uri.getPort() : "";
        Map<String, Object> props = new HashMap<>();
        // SSL obligatoire chez Neon, avec vérification du certificat ; l'authentification SCRAM est négociée par le pilote
        props.put("spring.datasource.url", "jdbc:postgresql://" + uri.getHost() + port + uri.getRawPath() + "?"
            + DatabaseVariables.sslParameters(DatabaseVariables.DEFAULT_SSL_MODE));
        props.put("spring.datasource.username", user);
        props.put("spring.datasource.password", password);
        // Petite application : peu de connexions ; Neon met la base en veille quand elle ne sert pas
        props.put("spring.datasource.hikari.maximum-pool-size", "5");
        props.put("spring.datasource.hikari.minimum-idle", "0");
        props.put("spring.datasource.hikari.idle-timeout", "120000");
        return props;
    }

    private static Map<String, String> readDotEnv() {
        for (String name : new String[] {".env.local", ".env"}) {
            Path file = Path.of(name);
            if (Files.isRegularFile(file)) {
                try {
                    return parse(Files.readAllLines(file, StandardCharsets.UTF_8));
                } catch (IOException e) {
                    throw new IllegalStateException("Lecture de " + file.toAbsolutePath() + " impossible", e);
                }
            }
        }
        return Map.of();
    }

    /** Format {@code CLE=valeur} ou {@code CLE="valeur"}, lignes vides et commentaires ignorés. */
    static Map<String, String> parse(Iterable<String> lines) {
        Map<String, String> values = new HashMap<>();
        for (String line : lines) {
            String l = line.strip();
            if (l.isEmpty() || l.startsWith("#") || !l.contains("=")) {
                continue;
            }
            if (l.startsWith("export ")) {
                l = l.substring(7).strip();
            }
            String k = l.substring(0, l.indexOf('=')).strip();
            String v = l.substring(l.indexOf('=') + 1).strip();
            if (v.length() >= 2 && (v.startsWith("\"") && v.endsWith("\"") || v.startsWith("'") && v.endsWith("'"))) {
                v = v.substring(1, v.length() - 1);
            }
            values.put(k, v);
        }
        return values;
    }
}
