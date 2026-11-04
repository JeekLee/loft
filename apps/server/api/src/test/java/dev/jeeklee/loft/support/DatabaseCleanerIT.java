package dev.jeeklee.loft.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@IntegrationTest
class DatabaseCleanerIT {

    @Autowired
    DataSource dataSource;

    @Autowired
    DatabaseCleaner cleaner;

    @AfterEach
    void dropProbe() throws SQLException {
        execute("drop table if exists loft.cleaner_probe");
    }

    @Test
    void truncatesLoftTablesButKeepsFlywayHistory() throws SQLException {
        execute("create table loft.cleaner_probe (id bigserial primary key, name text)");
        execute("insert into loft.cleaner_probe (name) values ('a'), ('b')");

        cleaner.clean();

        assertThat(count("loft.cleaner_probe")).isZero();
        assertThat(count("loft.flyway_schema_history")).isPositive();
    }

    private void execute(String sql) throws SQLException {
        try (Connection c = dataSource.getConnection();
                Statement s = c.createStatement()) {
            s.execute(sql);
        }
    }

    private int count(String table) throws SQLException {
        try (Connection c = dataSource.getConnection();
                Statement s = c.createStatement();
                ResultSet rs = s.executeQuery("select count(*) from " + table)) {
            rs.next();
            return rs.getInt(1);
        }
    }
}
