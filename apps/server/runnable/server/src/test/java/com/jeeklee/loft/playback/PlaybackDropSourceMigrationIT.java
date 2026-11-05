package com.jeeklee.loft.playback;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.support.IntegrationTest;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.jdbc.JdbcConnectionDetails;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

@IntegrationTest
class PlaybackDropSourceMigrationIT {

    private static final String DATABASE = "loft_playback_drop_check";

    @Autowired
    JdbcConnectionDetails connection;

    @BeforeEach
    void createDatabase() throws SQLException {
        execute("drop database if exists " + DATABASE);
        execute("create database " + DATABASE);
    }

    @AfterEach
    void dropDatabase() throws SQLException {
        execute("drop database if exists " + DATABASE + " with (force)");
    }

    @Test
    void removesYouTubeAndDensifiesEveryChannelWithoutReordering() {
        DriverManagerDataSource dataSource =
                new DriverManagerDataSource(databaseUrl(), connection.getUsername(), connection.getPassword());
        flyway(dataSource).target("11").load().migrate();
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        for (String channel : java.util.List.of("hall", "studio:mixed", "studio:empty", "studio:untouched")) {
            jdbc.update("insert into loft.playback_channel(channel_id) values (?)", channel);
            String[] sources = channel.endsWith("empty")
                    ? new String[] {"YOUTUBE", "YOUTUBE"}
                    : channel.endsWith("untouched")
                            ? new String[] {"UPLOAD", "SOUNDCLOUD"}
                            : new String[] {"YOUTUBE", "UPLOAD", "YOUTUBE", "SOUNDCLOUD", "UPLOAD", "YOUTUBE"};
            for (int i = 0; i < sources.length; i++) {
                jdbc.update(
                        "insert into loft.playback_item(id,channel_id,position,source,source_ref,title,duration_ms,"
                                + "added_by_user_id,added_by_name,created_at) values (?, ?, ?, ?, ?, ?, 10000, ?, 'adder', now())",
                        java.util.UUID.randomUUID(),
                        channel,
                        i * 2L,
                        sources[i],
                        "ref" + i,
                        "title" + i,
                        java.util.UUID.randomUUID());
            }
        }
        flyway(dataSource).load().migrate();
        assertThat(jdbc.queryForObject("select count(*) from loft.playback_item where source='YOUTUBE'", Integer.class))
                .isZero();
        for (String channel : java.util.List.of("hall", "studio:mixed")) {
            assertThat(jdbc.queryForList(
                            "select title from loft.playback_item where channel_id=? order by position",
                            String.class,
                            channel))
                    .containsExactly("title1", "title3", "title4");
            assertThat(jdbc.queryForList(
                            "select position from loft.playback_item where channel_id=? order by position",
                            Long.class,
                            channel))
                    .containsExactly(0L, 1L, 2L);
        }
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.playback_item where channel_id='studio:empty'", Integer.class))
                .isZero();
        assertThat(jdbc.queryForList(
                        "select title from loft.playback_item where channel_id='studio:untouched' order by position",
                        String.class))
                .containsExactly("title0", "title1");
        assertThat(jdbc.queryForObject("select to_regclass('loft.hall_playlist_seeds')", String.class))
                .isNull();
        assertThat(jdbc.queryForObject("select to_regclass('loft.hall_playlist_seed_receipts')", String.class))
                .isNull();
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> jdbc.update("update loft.playback_item set source='YOUTUBE'"))
                .hasMessageContaining("playback_item_source_ck");
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> jdbc.update("update loft.playback_item set position=0 where channel_id='hall'"))
                .hasMessageContaining("playback_item_position_uq");
    }

    private static org.flywaydb.core.api.configuration.FluentConfiguration flyway(DriverManagerDataSource dataSource) {
        // Same settings as application.yml (spring.flyway.schemas/default-schema), same classpath migrations.
        return Flyway.configure()
                .dataSource(dataSource)
                .schemas("loft")
                .defaultSchema("loft")
                .locations("classpath:db/migration");
    }

    private static int count(JdbcTemplate jdbc, String table) {
        Integer count = jdbc.queryForObject("select count(*) from loft." + table, Integer.class);
        return count == null ? -1 : count;
    }

    private String databaseUrl() {
        // jdbc:postgresql://host:port/<db>[?params] -> same server, the check database.
        return connection.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + DATABASE + "$1");
    }

    private void execute(String sql) throws SQLException {
        try (Connection admin = DriverManager.getConnection(
                        connection.getJdbcUrl(), connection.getUsername(), connection.getPassword());
                Statement statement = admin.createStatement()) {
            statement.execute(sql);
        }
    }
}
