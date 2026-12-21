package xyz.jupp.discord.database;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import xyz.jupp.discord.utils.SecretKey;

import javax.sql.DataSource;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Verbindung zu PostgreSQL. Fehler kommen immer als {@link DatabaseException} (eine RuntimeException) an. */
public final class Database {
    private Database() {}

    public static final class DatabaseException extends RuntimeException {
        DatabaseException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    @FunctionalInterface
    interface RowMapper<T> {
        T map(ResultSet row) throws SQLException;
    }

    private static final long CONNECTION_TIMEOUT_MILLIS = 5_000;
    /** So lange darf die Datenbank beim Start des Bots noch hochfahren. */
    private static final long STARTUP_TIMEOUT_MILLIS = 30_000;

    private static volatile HikariDataSource dataSource;

    /**
     * Verbindet sich und legt fehlende Tabellen an. Muss vor allen anderen Aufrufen laufen.
     * Fällt die Datenbank später aus, verbindet sich der Pool von selbst wieder.
     */
    public static void connect() {
        connect(SecretKey.databaseUrl, SecretKey.databaseUser, SecretKey.databasePassword);
    }

    static synchronized void connect(@NotNull String url, @NotNull String user, @NotNull String password) {
        if (dataSource != null) return;
        HikariConfig config = new HikariConfig();
        config.setPoolName("postgres");
        config.setJdbcUrl(url);
        config.setUsername(user);
        config.setPassword(password);
        config.setMaximumPoolSize(4);
        config.setConnectionTimeout(CONNECTION_TIMEOUT_MILLIS);
        config.setInitializationFailTimeout(STARTUP_TIMEOUT_MILLIS);
        // ohne Grenze würde eine abgerissene Verbindung den Aufrufer für immer festhalten
        config.addDataSourceProperty("socketTimeout", "30");
        config.addDataSourceProperty("tcpKeepAlive", "true");

        HikariDataSource connected = new HikariDataSource(config);
        try {
            createTables(connected);
        } catch (DatabaseException e) {
            connected.close();
            throw e;
        }
        dataSource = connected;
    }

    /** Legt fehlende Tabellen an, vorhandene bleiben unverändert. */
    static void createTables(@NotNull DataSource source) {
        try (Connection connection = source.getConnection(); Statement statement = connection.createStatement()) {
            statement.setEscapeProcessing(false); // schema.sql ist reines SQL
            statement.execute(readSchema());
        } catch (SQLException | IOException e) {
            throw new DatabaseException("could not create tables: " + e.getMessage(), e);
        }
    }

    static DataSource dataSource() {
        return dataSource;
    }

    static boolean isConnected() {
        return dataSource != null;
    }

    private static String readSchema() throws IOException {
        try (InputStream schema = Database.class.getResourceAsStream("/schema.sql")) {
            if (schema == null) throw new IOException("schema.sql is missing in the jar");
            return new String(schema.readAllBytes(), StandardCharsets.UTF_8);
        }
    }


    static int update(@NotNull String sql, @Nullable Object... parameters) {
        return run(sql, parameters, PreparedStatement::executeUpdate);
    }

    /** Auch für INSERT/UPDATE ... RETURNING */
    static <T> List<T> query(@NotNull String sql, @NotNull RowMapper<T> mapper, @Nullable Object... parameters) {
        return run(sql, parameters, statement -> {
            List<T> rows = new ArrayList<>();
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) rows.add(mapper.map(result));
            }
            return rows;
        });
    }

    static <T> Optional<T> queryFirst(@NotNull String sql, @NotNull RowMapper<T> mapper, @Nullable Object... parameters) {
        return query(sql, mapper, parameters).stream().findFirst();
    }

    @FunctionalInterface
    private interface Execution<T> {
        T execute(PreparedStatement statement) throws SQLException;
    }

    private static <T> T run(String sql, Object[] parameters, Execution<T> execution) {
        HikariDataSource source = dataSource;
        if (source == null) throw new DatabaseException("database is not connected", null);
        try (Connection connection = source.getConnection(); PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < parameters.length; i++) {
                Object value = parameters[i] instanceof Instant instant ? OffsetDateTime.ofInstant(instant, ZoneOffset.UTC) : parameters[i];
                statement.setObject(i + 1, value);
            }
            return execution.execute(statement);
        } catch (SQLException e) {
            throw new DatabaseException("database access failed: " + e.getMessage(), e);
        }
    }

    @Nullable
    static Instant instant(@NotNull ResultSet row, @NotNull String column) throws SQLException {
        OffsetDateTime value = row.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}
