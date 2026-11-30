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
 * {@code neon} profile: connects Estafette to a Neon database (Lakebase Postgres) using the variables that
 * Neon provides ({@code neon deploy} / {@code neon env pull}):
 * <ul>
 *   <li>{@code DATABASE_URL}: <b>pooled</b> connection (PgBouncer), recommended by Neon for application traffic;</li>
 *   <li>{@code DATABASE_URL_UNPOOLED}: <b>direct</b> connection, recommended for heavy operations
 *       (database copy: {@code estafette.neon.direct=true}).</li>
 * </ul>
 * The variables are read from the environment or, failing that, from the {@code .env.local} (or {@code .env}) file
 * in the current folder. They use the {@code postgresql://user:password@host/db?…} format, which is translated
 * into a JDBC configuration. These settings take precedence over {@code config/application.yml}.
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

    /** {@code postgresql://user:pass@host[:port]/db?…} → {@code spring.datasource.*} properties. */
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
        // SSL is mandatory at Neon, with certificate verification; SCRAM authentication is negotiated by the driver
        props.put("spring.datasource.url", "jdbc:postgresql://" + uri.getHost() + port + uri.getRawPath() + "?"
            + DatabaseVariables.sslParameters(DatabaseVariables.DEFAULT_SSL_MODE));
        props.put("spring.datasource.username", user);
        props.put("spring.datasource.password", password);
        // Small application: few connections; Neon suspends the database when it is not used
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

    /** {@code KEY=value} or {@code KEY="value"} format; blank lines and comments are ignored. */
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
