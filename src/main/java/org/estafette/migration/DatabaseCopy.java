package org.estafette.migration;

import java.sql.Blob;
import java.sql.Clob;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.sql.DataSource;

import org.estafette.facebook.TokenCipher;
import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.jdbc.DataSourceBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Copie complète d'une autre base Estafette (H2, MariaDB, PostgreSQL…) vers la base configurée,
 * puis arrêt de l'application. Activée seulement si {@code estafette.copy-from.url} est renseigné :
 * <pre>
 *   --estafette.copy-from.url=jdbc:mariadb://serveur:3306/estafette
 *   --estafette.copy-from.username=…  --estafette.copy-from.password=…
 *   [--estafette.copy-from.overwrite=true]   (si la base cible contient déjà des données)
 * </pre>
 * Tout est copié dans une seule transaction : en cas d'erreur, la base cible reste inchangée.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
@ConditionalOnExpression("!'${estafette.copy-from.url:}'.isBlank()")
public class DatabaseCopy implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DatabaseCopy.class);

    /** Ordre imposé par les clés étrangères (inverse pour vider la cible). */
    static final List<String> TABLES = List.of("app_user", "facebook_connection", "post", "post_image", "stored_image",
        "mentionable_page");
    private static final List<String> IDENTITY_TABLES = List.of("app_user", "post", "mentionable_page");
    /** Tables apparues dans une version plus récente : absentes d'une base source ancienne, elles sont ignorées. */
    private static final List<String> OPTIONAL_TABLES = List.of("mentionable_page");

    private final DataSource target;
    private final PlatformTransactionManager transactions;
    private final ConfigurableApplicationContext context;
    private final TokenCipher cipher;
    private final String sourceUrl;
    private final String sourceUser;
    private final String sourcePassword;
    private final String targetUrl;
    private final boolean overwrite;
    private final boolean exitWhenDone;

    public DatabaseCopy(DataSource target, PlatformTransactionManager transactions, ConfigurableApplicationContext context,
                        TokenCipher cipher,
                        @Value("${estafette.copy-from.url}") String sourceUrl,
                        @Value("${estafette.copy-from.username:}") String sourceUser,
                        @Value("${estafette.copy-from.password:}") String sourcePassword,
                        @Value("${spring.datasource.url:}") String targetUrl,
                        @Value("${estafette.copy-from.overwrite:false}") boolean overwrite,
                        @Value("${estafette.copy-from.exit:true}") boolean exitWhenDone) {
        this.target = target;
        this.transactions = transactions;
        this.context = context;
        this.cipher = cipher;
        this.sourceUrl = sourceUrl.strip();
        this.sourceUser = sourceUser;
        this.sourcePassword = sourcePassword;
        this.targetUrl = targetUrl;
        this.overwrite = overwrite;
        this.exitWhenDone = exitWhenDone;
    }

    @Override
    public void run(ApplicationArguments args) {
        int status = 0;
        try {
            copy();
        } catch (RuntimeException e) {
            log.error("COPIE ÉCHOUÉE, la base cible n'a pas été modifiée : {}", e.getMessage(), e);
            status = 1;
        }
        if (exitWhenDone) {
            int code = status;
            System.exit(SpringApplication.exit(context, () -> code));
        }
    }

    /** Copie toutes les tables ; renvoie le nombre de lignes copiées par table. */
    public Map<String, Integer> copy() {
        if (sourceUrl.equals(targetUrl)) {
            throw new IllegalStateException("La base source et la base cible sont identiques : " + sourceUrl);
        }
        log.info("Copie de {} vers {}", sourceUrl, targetUrl);
        JdbcTemplate targetJdbc = new JdbcTemplate(target);
        checkTargetIsEmpty(targetJdbc);

        try (HikariDataSource source = DataSourceBuilder.create().type(HikariDataSource.class)
                .url(sourceUrl).username(sourceUser).password(sourcePassword).build()) {
            Map<String, Integer> copied = new TransactionTemplate(transactions).execute(tx -> {
                for (String table : TABLES.reversed()) {
                    targetJdbc.update("DELETE FROM " + table);
                }
                Map<String, Integer> counts = new LinkedHashMap<>();
                for (String table : TABLES) {
                    counts.put(table, copyTable(source, targetJdbc, table));
                }
                resetIdentities(targetJdbc);
                for (String table : TABLES) {
                    Integer inTarget = targetJdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
                    if (!counts.get(table).equals(inTarget)) {
                        throw new IllegalStateException("Table " + table + " : " + counts.get(table) + " lignes lues, " + inTarget + " écrites");
                    }
                }
                return counts;
            });
            counts(copied).forEach(line -> log.info("  {}", line));
            checkFacebookToken(targetJdbc);
            log.info("COPIE TERMINÉE. Redémarrez Estafette normalement (sans estafette.copy-from.url).");
            return copied;
        }
    }

    private void checkTargetIsEmpty(JdbcTemplate targetJdbc) {
        Integer posts = targetJdbc.queryForObject("SELECT COUNT(*) FROM post", Integer.class);
        Integer users = targetJdbc.queryForObject("SELECT COUNT(*) FROM app_user", Integer.class);
        // un seul utilisateur = le compte « admin » créé automatiquement au premier démarrage
        if ((posts > 0 || users > 1) && !overwrite) {
            throw new IllegalStateException("La base cible contient déjà des données (" + users + " utilisateur(s), "
                + posts + " publication(s)). Ajoutez --estafette.copy-from.overwrite=true pour les remplacer.");
        }
    }

    private int copyTable(DataSource source, JdbcTemplate targetJdbc, String table) {
        Map<String, Column> targetTypes = columnTypes(targetJdbc.getDataSource(), table);
        Map<String, Column> sourceTypes;
        try {
            sourceTypes = columnTypes(source, table);
        } catch (IllegalStateException e) {
            if (!OPTIONAL_TABLES.contains(table)) {
                throw e;
            }
            log.info("  {} : absente de la base source (version plus ancienne), ignorée", table);
            return 0;
        }
        List<String> columns = new ArrayList<>(sourceTypes.keySet());
        columns.retainAll(targetTypes.keySet());
        if (columns.isEmpty()) {
            return 0;
        }
        String list = String.join(", ", columns);
        String insert = "INSERT INTO " + table + " (" + list + ") VALUES (" + "?, ".repeat(columns.size() - 1) + "?)";
        int[] count = {0};
        new JdbcTemplate(source).query("SELECT " + list + " FROM " + table, rs -> {
            Object[] values = new Object[columns.size()];
            for (int i = 0; i < columns.size(); i++) {
                values[i] = read(rs, i + 1, sourceTypes.get(columns.get(i)), targetTypes.get(columns.get(i)));
            }
            targetJdbc.update(insert, values);
            count[0]++;
        });
        log.info("  {} : {} ligne(s)", table, count[0]);
        return count[0];
    }

    /** Type d'une colonne. Le NOM du type sert à repérer le fuseau : le pilote PostgreSQL déclare un timestamptz en TIMESTAMP. */
    record Column(int type, String typeName) {
        boolean isTimestamp() {
            return type == Types.TIMESTAMP || type == Types.TIMESTAMP_WITH_TIMEZONE;
        }

        boolean hasTimeZone() {
            String n = typeName.toLowerCase(Locale.ROOT);
            return type == Types.TIMESTAMP_WITH_TIMEZONE || n.contains("timestamptz") || n.contains("with time zone");
        }
    }

    /** Lit une valeur et l'adapte au type de la colonne cible (dates, CLOB/BLOB). */
    static Object read(ResultSet rs, int index, Column source, Column target) throws SQLException {
        if (source.isTimestamp()) {
            OffsetDateTime instant = source.hasTimeZone()
                ? rs.getObject(index, OffsetDateTime.class)
                : toUtc(rs.getObject(index, LocalDateTime.class)); // sans fuseau : Estafette y enregistre l'heure UTC
            if (instant == null) {
                return null;
            }
            return target.hasTimeZone() ? instant : instant.withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime();
        }
        Object value = rs.getObject(index);
        if (value instanceof Clob clob) {
            return clob.getSubString(1, (int) clob.length());
        }
        if (value instanceof Blob blob) {
            return blob.getBytes(1, (int) blob.length());
        }
        return value;
    }

    private static OffsetDateTime toUtc(LocalDateTime local) {
        return local == null ? null : local.atOffset(ZoneOffset.UTC);
    }

    /** Noms de colonnes (minuscules) et types d'une table. */
    private static Map<String, Column> columnTypes(DataSource ds, String table) {
        try (Connection c = ds.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT * FROM " + table + " WHERE 1 = 0");
             ResultSet rs = ps.executeQuery()) {
            ResultSetMetaData md = rs.getMetaData();
            Map<String, Column> types = new LinkedHashMap<>();
            for (int i = 1; i <= md.getColumnCount(); i++) {
                types.put(md.getColumnName(i).toLowerCase(Locale.ROOT), new Column(md.getColumnType(i), md.getColumnTypeName(i)));
            }
            return types;
        } catch (SQLException e) {
            throw new IllegalStateException("Table " + table + " illisible : " + e.getMessage(), e);
        }
    }

    /** Les identifiants ont été copiés tels quels : les prochains doivent repartir après le plus grand. */
    private void resetIdentities(JdbcTemplate targetJdbc) {
        String product = targetJdbc.execute((Connection c) -> {
            DatabaseMetaData md = c.getMetaData();
            return md.getDatabaseProductName().toLowerCase(Locale.ROOT);
        });
        for (String table : IDENTITY_TABLES) {
            Long max = targetJdbc.queryForObject("SELECT COALESCE(MAX(id), 0) FROM " + table, Long.class);
            if (product.contains("postgres")) {
                targetJdbc.queryForObject("SELECT setval(pg_get_serial_sequence('" + table + "', 'id'), ?, ?)",
                    Long.class, Math.max(max, 1), max > 0);
            } else if (product.contains("h2")) {
                targetJdbc.execute("ALTER TABLE " + table + " ALTER COLUMN id RESTART WITH " + (max + 1));
            } else {
                targetJdbc.execute("ALTER TABLE " + table + " AUTO_INCREMENT = " + (max + 1)); // MariaDB / MySQL
            }
        }
    }

    private void checkFacebookToken(JdbcTemplate targetJdbc) {
        List<String> tokens = targetJdbc.queryForList("SELECT page_access_token FROM facebook_connection", String.class);
        for (String token : tokens) {
            if (TokenCipher.isEncrypted(token) && cipher.decrypt(token) == null) {
                log.warn("Le jeton Facebook copié est ILLISIBLE avec la clé de chiffrement de cette installation : "
                    + "utilisez la même clé que la source (ESTAFETTE_SECRET_KEY = contenu de config/secret.key), "
                    + "ou reconnectez la page après la copie.");
            } else {
                log.info("  jeton Facebook : lisible avec la clé de chiffrement de cette installation.");
            }
        }
    }

    private static List<String> counts(Map<String, Integer> copied) {
        return copied.entrySet().stream().map(e -> e.getKey() + " = " + e.getValue()).toList();
    }
}
