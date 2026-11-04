package dev.jeeklee.loft.identity;

import static org.assertj.core.api.Assertions.assertThat;

import dev.jeeklee.loft.support.DatabaseCleaner;
import dev.jeeklee.loft.support.IntegrationTest;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.session.jdbc.JdbcIndexedSessionRepository;

/** HTTP sessions live in PostgreSQL ({@code loft.spring_session}, Flyway V3) for 30 days of inactivity. */
@IntegrationTest
class SpringSessionJdbcIT {

    @Autowired
    FindByIndexNameSessionRepository<? extends Session> sessions;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    DatabaseCleaner cleaner;

    @Test
    void sessionsAreStoredInTheLoftSchemaWithThirtyDayTimeout() {
        assertThat(sessions).isInstanceOf(JdbcIndexedSessionRepository.class);
        String id = saveSession("0190f3a0-0000-7000-8000-000000000001");

        assertThat(sessions.findById(id)).isNotNull();
        assertThat(sessions.findByPrincipalName("0190f3a0-0000-7000-8000-000000000001"))
                .containsKey(id);
        assertThat(jdbc.queryForObject(
                        "select max_inactive_interval from loft.spring_session where session_id = ?",
                        Integer.class,
                        id))
                .isEqualTo((int) Duration.ofDays(30).toSeconds());
        assertThat(jdbc.queryForObject("select count(*) from loft.spring_session_attributes", Integer.class))
                .isPositive();
    }

    @Test
    void databaseCleanerClearsSessionAndUserTables() {
        saveSession("0190f3a0-0000-7000-8000-000000000002");
        jdbc.update("insert into loft.users (id, google_subject, email, role, created_at, last_login_at, version)"
                + " values ('0190f3a0-0000-7000-8000-000000000002', 's', 'e@example.com', 'USER', now(), now(), 0)");

        cleaner.clean();

        for (String table : new String[] {"spring_session", "spring_session_attributes", "users"}) {
            assertThat(jdbc.queryForObject("select count(*) from loft." + table, Integer.class))
                    .as(table)
                    .isZero();
        }
    }

    @SuppressWarnings("unchecked")
    private String saveSession(String principal) {
        FindByIndexNameSessionRepository<Session> repository = (FindByIndexNameSessionRepository<Session>) sessions;
        Session session = repository.createSession();
        session.setAttribute(FindByIndexNameSessionRepository.PRINCIPAL_NAME_INDEX_NAME, principal);
        repository.save(session);
        return session.getId();
    }
}
