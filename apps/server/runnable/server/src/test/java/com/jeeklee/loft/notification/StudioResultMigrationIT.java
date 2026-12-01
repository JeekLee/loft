package com.jeeklee.loft.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.notification.application.port.NotificationPusher;
import com.jeeklee.loft.notification.application.service.NotificationService;
import com.jeeklee.loft.studio.application.event.StudioApplicationRejected;
import com.jeeklee.loft.studio.domain.model.application.ApplicationId;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.common.Reason;
import com.jeeklee.loft.studio.domain.model.common.StudioName;
import com.jeeklee.loft.support.IntegrationTest;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.flyway.FlywayMigrationStrategy;
import org.springframework.boot.autoconfigure.jdbc.JdbcConnectionDetails;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Exercises an upgraded inbox and new producer events in the same isolated database. */
@IntegrationTest
@org.junit.jupiter.api.extension.ExtendWith(com.jeeklee.loft.support.NotificationOutboxTestDelivery.class)
@Import(StudioResultMigrationIT.UpgradeConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class StudioResultMigrationIT {
    private static final String DATABASE = "loft_studio_result_upgrade";
    private static final UUID RECIPIENT = UUID.randomUUID();
    private static final String ELIGIBLE = UUID.randomUUID().toString();
    private static final String ACKED = UUID.randomUUID().toString();
    private static final String EXPIRED = UUID.randomUUID().toString();

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    NotificationService notifications;

    @Autowired
    ApplicationEventPublisher events;

    @Autowired
    com.jeeklee.loft.studio.application.port.IntegrationEvents facts;

    @Autowired
    PlatformTransactionManager manager;

    @MockitoBean
    NotificationPusher pusher;

    private void publishDecision(Object event) {
        switch (event) {
            case com.jeeklee.loft.studio.application.event.StudioApplicationApproved e -> facts.publish(e);
            case StudioApplicationRejected e -> facts.publish(e);
            case com.jeeklee.loft.studio.application.event.StudioRevoked e -> facts.publish(e);
            default -> throw new IllegalArgumentException("Not a studio decision");
        }
    }

    @Test
    void migratedResultSurvivesDropAndCoexistsWithOneReplaySafeNewDecision() {
        assertThat(jdbc.queryForObject("select current_database()", String.class))
                .isEqualTo(DATABASE);
        assertThat(jdbc.queryForObject("select to_regclass('loft.studio_notice')", String.class))
                .isNull();
        assertThat(jdbc.queryForList("select id from loft.notification", String.class))
                .containsExactly(ELIGIBLE);
        assertThat(notifications.page(RECIPIENT, null, 20).items()).hasSize(1);
        verifyNoInteractions(pusher);

        // The decision identifier deliberately equals the migrated notice id; the namespaces must differ.
        var event = new StudioApplicationRejected(
                new ApplicationId(ELIGIBLE),
                new MemberId(RECIPIENT.toString()),
                StudioName.of("새 결정"),
                Reason.of("새 이유"));
        var tx = new TransactionTemplate(manager);
        tx.executeWithoutResult(status -> {
            publishDecision(event);
            publishDecision(event);
            verifyNoInteractions(pusher);
        });
        com.jeeklee.loft.support.NotificationOutboxTestDelivery.awaitSettled(jdbc);
        assertThat(notifications.page(RECIPIENT, null, 20).items()).hasSize(2);
        assertThat(jdbc.queryForList("select dedupe_key from loft.notification", String.class))
                .containsExactlyInAnyOrder(
                        "studio-notice:" + ELIGIBLE, "studio-decision:application:" + ELIGIBLE + ":rejected");
        verify(pusher, times(1))
                .changed(
                        eq(RECIPIENT),
                        argThat(items -> items.size() == 1
                                && !items.getFirst().id().equals(ELIGIBLE)
                                && items.getFirst().studio().name().equals("새 결정")),
                        eq(2L));
        reset(pusher);
        tx.executeWithoutResult(status -> publishDecision(event));
        com.jeeklee.loft.support.NotificationOutboxTestDelivery.awaitSettled(jdbc);
        assertThat(notifications.page(RECIPIENT, null, 20).items()).hasSize(2);
        assertThat(jdbc.queryForObject("select count(*) from loft.notification where id=?", Integer.class, ELIGIBLE))
                .isEqualTo(1);
        verifyNoInteractions(pusher);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class UpgradeConfig {
        @Bean(destroyMethod = "close")
        @Primary
        IsolatedConnection upgradeConnection(@Qualifier("postgresConnectionDetails") JdbcConnectionDetails admin)
                throws SQLException {
            return new IsolatedConnection(admin);
        }

        @Bean
        FlywayMigrationStrategy seededUpgrade() {
            return flyway -> {
                Flyway.configure()
                        .configuration(flyway.getConfiguration())
                        .target("23")
                        .load()
                        .migrate();
                JdbcTemplate upgrade =
                        new JdbcTemplate(flyway.getConfiguration().getDataSource());
                upgrade.update(
                        "insert into loft.studio_notice(id,recipient_id,kind,studio_name,reason,created_at,acked_at) "
                                + "values (?,?,'REJECTED','옛 결과','옛 이유',now()-interval '1 day',null),"
                                + "(?,?,'REJECTED','확인됨','옛 이유',now()-interval '1 day',now()),"
                                + "(?,?,'REJECTED','오래됨','옛 이유',now()-interval '31 days',null)",
                        ELIGIBLE,
                        RECIPIENT.toString(),
                        ACKED,
                        RECIPIENT.toString(),
                        EXPIRED,
                        RECIPIENT.toString());
                Flyway.configure()
                        .configuration(flyway.getConfiguration())
                        .target("24")
                        .load()
                        .migrate();
                assertThat(upgrade.queryForList("select id from loft.notification", String.class))
                        .containsExactly(ELIGIBLE);
                var migrated = upgrade.queryForMap("select * from loft.notification where id=?", ELIGIBLE);
                assertThat(migrated)
                        .containsEntry("dedupe_key", "studio-notice:" + ELIGIBLE)
                        .containsEntry("recipient_id", RECIPIENT)
                        .containsEntry("kind", "STUDIO_REJECTED")
                        .containsEntry("read_at", null);
                assertThat(upgrade.queryForObject("select count(*) from loft.studio_notice", Integer.class))
                        .isEqualTo(3);
                flyway.migrate(); // All remaining migrations, including the destructive drop (V25).
                assertThat(upgrade.queryForObject("select to_regclass('loft.studio_notice')", String.class))
                        .isNull();
                assertThat(upgrade.queryForMap("select * from loft.notification where id=?", ELIGIBLE))
                        .containsAllEntriesOf(migrated); // Later migrations add internal delivery metadata.
            };
        }
    }

    /** Spring closes the dependent pool before destroying its connection details and dropping the database. */
    static class IsolatedConnection implements JdbcConnectionDetails, AutoCloseable {
        private final JdbcConnectionDetails admin;

        IsolatedConnection(JdbcConnectionDetails admin) throws SQLException {
            this.admin = admin;
            execute("create database " + DATABASE);
        }

        @Override
        public String getJdbcUrl() {
            return admin.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + DATABASE + "$1");
        }

        @Override
        public String getUsername() {
            return admin.getUsername();
        }

        @Override
        public String getPassword() {
            return admin.getPassword();
        }

        @Override
        public void close() throws SQLException {
            execute("drop database if exists " + DATABASE + " with (force)");
        }

        private void execute(String sql) throws SQLException {
            try (Connection connection =
                            DriverManager.getConnection(admin.getJdbcUrl(), admin.getUsername(), admin.getPassword());
                    Statement statement = connection.createStatement()) {
                statement.execute(sql);
            }
        }
    }
}
