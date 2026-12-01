package com.jeeklee.loft.support;

import com.jeeklee.loft.api.config.RateLimitConfig;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/**
 * Truncates every table in the {@code loft} schema except {@code flyway_schema_history}, then puts back the rows
 * the Flyway migrations seeded (reference data the code treats as invariants, e.g. studio floor 2 and the public
 * studios; ruling R21). The migrations stay the only source of those rows: once per database, right after they
 * ran, every non-empty {@code loft} table is copied into the {@code loft_seed} schema, and {@link #clean()}
 * restores from that copy. ITs never insert seed rows themselves. Its extension also resets the HTTP rate-limit
 * budgets after each test (KI-025).
 */
public class DatabaseCleaner implements SmartInitializingSingleton {

    private static final String SCHEMA = "loft";
    private static final String SEED_SCHEMA = "loft_seed";
    private static final String FLYWAY_HISTORY = "flyway_schema_history";

    private final DataSource dataSource;

    public DatabaseCleaner(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    /**
     * Runs after every singleton, so Flyway has migrated. The first context of the JVM takes the snapshot; later
     * contexts find it (the database is shared and always back in its seeded state between tests).
     */
    @Override
    public void afterSingletonsInstantiated() {
        snapshotSeeds();
    }

    public void clean() {
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(30);
        while (true) {
            try {
                cleanOnce();
                return;
            } catch (IllegalStateException failure) {
                if (!(failure.getCause() instanceof SQLException sql)
                        || !"55P03".equals(sql.getSQLState())
                        || System.nanoTime() >= deadline) throw failure;
                // Acquire all locks without waiting while holding a subset. Cached contexts can still have
                // a finishing after-commit reader, whose lock order need not match TRUNCATE's table order.
                java.util.concurrent.locks.LockSupport.parkNanos(
                        java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(10));
                if (Thread.currentThread().isInterrupted()) throw failure;
            }
        }
    }

    private void cleanOnce() {
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement()) {
            List<String> tables = tables(statement, SCHEMA);
            tables.remove(FLYWAY_HISTORY);
            List<String> seeded = tables(statement, SEED_SCHEMA);
            boolean autoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try {
                if (!tables.isEmpty()) {
                    statement.execute("lock table "
                            + String.join(
                                    ", ",
                                    tables.stream()
                                            .map(t -> qualified(SCHEMA, t))
                                            .toList())
                            + " in access exclusive mode nowait");
                    statement.execute("truncate table "
                            + String.join(
                                    ", ",
                                    tables.stream()
                                            .map(t -> qualified(SCHEMA, t))
                                            .toList())
                            + " restart identity cascade");
                }
                // Seed rows go back in any order: foreign key triggers are off for this transaction only.
                statement.execute("set local session_replication_role = replica");
                for (String table : seeded) {
                    statement.execute("insert into " + qualified(SCHEMA, table) + " overriding system value"
                            + " select * from " + qualified(SEED_SCHEMA, table));
                }
                connection.commit();
            } catch (SQLException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(autoCommit);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to clean schema " + SCHEMA, e);
        }
    }

    private synchronized void snapshotSeeds() {
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement()) {
            try (ResultSet rs = statement.executeQuery(
                    "select 1 from information_schema.schemata where schema_name = '" + SEED_SCHEMA + "'")) {
                if (rs.next()) {
                    return;
                }
            }
            List<String> tables = tables(statement, SCHEMA);
            tables.remove(FLYWAY_HISTORY);
            statement.execute("create schema " + quote(SEED_SCHEMA));
            for (String table : tables) {
                boolean hasRows;
                try (ResultSet rs =
                        statement.executeQuery("select exists (select 1 from " + qualified(SCHEMA, table) + ")")) {
                    hasRows = rs.next() && rs.getBoolean(1);
                }
                if (hasRows) {
                    statement.execute("create table " + qualified(SEED_SCHEMA, table) + " as select * from "
                            + qualified(SCHEMA, table));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to snapshot the seed rows of schema " + SCHEMA, e);
        }
    }

    private static List<String> tables(Statement statement, String schema) throws SQLException {
        List<String> tables = new ArrayList<>();
        try (ResultSet rs = statement.executeQuery("select table_name from information_schema.tables"
                + " where table_schema = '" + schema + "' and table_type = 'BASE TABLE' order by table_name")) {
            while (rs.next()) {
                tables.add(rs.getString(1));
            }
        }
        return tables;
    }

    private static String qualified(String schema, String table) {
        return quote(schema) + "." + quote(table);
    }

    private static String quote(String identifier) {
        return '"' + identifier.replace("\"", "\"\"") + '"';
    }

    /**
     * Registered by {@link IntegrationTest}: cleans the database after each test method. If the test
     * already failed (e.g. the context did not load), a cleanup failure is dropped so it does not add
     * a second, misleading error to the report.
     */
    public static class AfterEachExtension
            implements AfterEachCallback, org.junit.jupiter.api.extension.BeforeEachCallback {
        @Override
        public void beforeEach(ExtensionContext context) {
            // Durable producers run in generic tests too, even with polling disabled. TRUNCATE removes registrations.
            SpringExtension.getApplicationContext(context)
                    .getBean(com.jeeklee.loft.shared.support.event.EventStore.class)
                    .registerConsumers();
        }

        @Override
        public void afterEach(ExtensionContext context) {
            try {
                var spring = SpringExtension.getApplicationContext(context);
                spring.getBean(DatabaseCleaner.class).clean();
                spring.getBeanProvider(CommittedEventRecorder.class).ifAvailable(CommittedEventRecorder::clear);
                // HTTP rate-limit budgets live as long as the cached context: start every test with none (KI-025).
                spring.getBeanProvider(RateLimitConfig.class).ifAvailable(RateLimitConfig::resetBudgets);
            } catch (RuntimeException e) {
                if (context.getExecutionException().isEmpty()) {
                    throw e;
                }
            }
        }
    }
}
