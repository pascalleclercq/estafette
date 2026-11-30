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
 * Full copy of another Estafette database (H2, MariaDB, PostgreSQL…) into the configured database,
 * then the application stops. Only active when {@code estafette.copy-from.url} is set:
 * <pre>
 *   --estafette.copy-from.url=jdbc:mariadb://server:3306/estafette
 *   --estafette.copy-from.username=…  --estafette.copy-from.password=…
 *   [--estafette.copy-from.overwrite=true]   (if the target database already contains data)
 * </pre>
 * Everything is copied in a single transaction: if anything fails, the target database is left unchanged.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
@ConditionalOnExpression("!'${estafette.copy-from.url:}'.isBlank()")
public class DatabaseCopy implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DatabaseCopy.class);

    /** Order required by foreign keys (reversed to empty the target). */
    static final List<String> TABLES = List.of("app_user", "facebook_connection", "post", "post_image", "stored_image",
        "mentionable_page");
    private static final List<String> IDENTITY_TABLES = List.of("app_user", "post", "mentionable_page");
    /** Tables added in a later version: missing from an older source database, they are skipped. */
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
            log.error("COPY FAILED, the target database was not modified: {}", e.getMessage(), e);
            status = 1;
        }
        if (exitWhenDone) {
            int code = status;
            System.exit(SpringApplication.exit(context, () -> code));
        }
    }

    /** Copies all tables; returns the number of rows copied per table. */
    public Map<String, Integer> copy() {
        if (sourceUrl.equals(targetUrl)) {
            throw new IllegalStateException("La base source et la base cible sont identiques : " + sourceUrl);
        }
        log.info("Copying {} to {}", sourceUrl, targetUrl);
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
            log.info("COPY COMPLETE. Restart Estafette normally (without estafette.copy-from.url).");
            return copied;
        }
    }

    private void checkTargetIsEmpty(JdbcTemplate targetJdbc) {
        Integer posts = targetJdbc.queryForObject("SELECT COUNT(*) FROM post", Integer.class);
        Integer users = targetJdbc.queryForObject("SELECT COUNT(*) FROM app_user", Integer.class);
        // a single user = the "admin" account created automatically on first startup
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
            log.info("  {}: missing from the source database (older version), skipped", table);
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

    /** Column type. The type NAME is used to detect time zones: the PostgreSQL driver reports a timestamptz as TIMESTAMP. */
    record Column(int type, String typeName) {
        boolean isTimestamp() {
            return type == Types.TIMESTAMP || type == Types.TIMESTAMP_WITH_TIMEZONE;
        }

        boolean hasTimeZone() {
            String n = typeName.toLowerCase(Locale.ROOT);
            return type == Types.TIMESTAMP_WITH_TIMEZONE || n.contains("timestamptz") || n.contains("with time zone");
        }
    }

    /** Reads a value and adapts it to the target column type (dates, CLOB/BLOB). */
    static Object read(ResultSet rs, int index, Column source, Column target) throws SQLException {
        if (source.isTimestamp()) {
            OffsetDateTime instant = source.hasTimeZone()
                ? rs.getObject(index, OffsetDateTime.class)
                : toUtc(rs.getObject(index, LocalDateTime.class)); // no time zone: Estafette stores UTC time there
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

    /** Column names (lower case) and types of a table. */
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

    /** IDs were copied as is: the next ones must start after the largest. */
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
                log.warn("The copied Facebook token is UNREADABLE with this installation's encryption key: "
                    + "use the same key as the source (ESTAFETTE_SECRET_KEY = content of config/secret.key), "
                    + "or reconnect the Page after the copy.");
            } else {
                log.info("  Facebook token: readable with this installation's encryption key.");
            }
        }
    }

    private static List<String> counts(Map<String, Integer> copied) {
        return copied.entrySet().stream().map(e -> e.getKey() + " = " + e.getValue()).toList();
    }
}
