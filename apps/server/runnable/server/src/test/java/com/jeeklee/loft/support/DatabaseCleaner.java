package com.jeeklee.loft.support;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/** Truncates every table in the {@code loft} schema except {@code flyway_schema_history}. */
public class DatabaseCleaner {

    private static final String SCHEMA = "loft";
    private static final String FLYWAY_HISTORY = "flyway_schema_history";

    private final DataSource dataSource;

    public DatabaseCleaner(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public void clean() {
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement()) {
            List<String> tables = new ArrayList<>();
            try (ResultSet rs = statement.executeQuery("select table_name from information_schema.tables"
                    + " where table_schema = '" + SCHEMA + "' and table_type = 'BASE TABLE'"
                    + " and table_name <> '" + FLYWAY_HISTORY + "'")) {
                while (rs.next()) {
                    tables.add(quote(SCHEMA) + "." + quote(rs.getString(1)));
                }
            }
            if (!tables.isEmpty()) {
                statement.execute("truncate table " + String.join(", ", tables) + " restart identity cascade");
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to clean schema " + SCHEMA, e);
        }
    }

    private static String quote(String identifier) {
        return '"' + identifier.replace("\"", "\"\"") + '"';
    }

    /**
     * Registered by {@link IntegrationTest}: cleans the database after each test method. If the test
     * already failed (e.g. the context did not load), a cleanup failure is dropped so it does not add
     * a second, misleading error to the report.
     */
    public static class AfterEachExtension implements AfterEachCallback {
        @Override
        public void afterEach(ExtensionContext context) {
            try {
                SpringExtension.getApplicationContext(context)
                        .getBean(DatabaseCleaner.class)
                        .clean();
            } catch (RuntimeException e) {
                if (context.getExecutionException().isEmpty()) {
                    throw e;
                }
            }
        }
    }
}
