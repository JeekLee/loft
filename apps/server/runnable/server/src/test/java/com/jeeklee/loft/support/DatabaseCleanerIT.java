package com.jeeklee.loft.support;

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

    @Test
    void restoresTheRowsTheMigrationsSeeded() throws SQLException {
        // Review S2 I2 / ruling R21: reference rows from Flyway (studio floor 2, the public studios) survive.
        execute("insert into loft.studio_floor (number, created_at) values (3, now())");
        execute("delete from loft.studio where id = 'public-1'");

        cleaner.clean();

        assertThat(strings("select number::text from loft.studio_floor order by number"))
                .containsExactly("2");
        assertThat(strings("select id || ':' || name from loft.studio order by id"))
                .containsExactly("public-1:공개 작업실 1", "public-2:공개 작업실 2");
    }

    private java.util.List<String> strings(String sql) throws SQLException {
        java.util.List<String> values = new java.util.ArrayList<>();
        try (Connection c = dataSource.getConnection();
                Statement s = c.createStatement();
                ResultSet rs = s.executeQuery(sql)) {
            while (rs.next()) {
                values.add(rs.getString(1));
            }
        }
        return values;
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
