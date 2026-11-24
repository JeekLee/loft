package com.jeeklee.loft.shared.setting.database.lock;

import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;

import com.jeeklee.loft.shared.lock.*;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;

@Tag("integration")
@SpringBootTest(
        classes = AdvisoryLockIT.Config.class,
        properties = {
            "spring.flyway.enabled=false",
            "spring.jpa.hibernate.ddl-auto=none",
            "spring.datasource.hikari.maximum-pool-size=5"
        })
class AdvisoryLockIT {
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:17");

    static {
        PG.start();
    }

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", PG::getJdbcUrl);
        r.add("spring.datasource.username", PG::getUsername);
        r.add("spring.datasource.password", PG::getPassword);
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    @Import({AdvisoryLockConfiguration.class, AdvisoryLockAspect.class, PgAdvisoryLocks.class})
    static class Config {
        @Bean
        Probe probe() {
            return new Probe();
        }
    }

    public static class Probe {
        @Transactional
        @AdvisoryLock(namespace = LockNamespace.UPLOAD_OWNER, key = "#key")
        public void locked(String key) {}

        @AdvisoryLock(namespace = LockNamespace.UPLOAD_OWNER, key = "#key")
        public void missingTransaction(String key) {
            throw new AssertionError("must fail before method");
        }
    }

    @Autowired
    Probe probe;

    @Autowired
    PgAdvisoryLocks locks;

    @Autowired
    PlatformTransactionManager manager;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void transactionAdviceStartsBeforeLockAdvice() {
        probe.locked("new-transaction");
    }

    @Test
    void annotationAndProgrammaticLocksFailFastWithoutTransaction() {
        assertThatThrownBy(() -> probe.missingTransaction("no-tx"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("active transaction");
        assertThatThrownBy(() -> locks.lock(LockNamespace.UPLOAD_OWNER, "no-tx"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("active transaction");
    }

    @Test
    void lockSurvivesAnnotatedMethodReturnUntilCommitOrRollback() throws Exception {
        for (boolean rollback : List.of(false, true)) {
            String key = "owner-" + rollback;
            CountDownLatch acquired = new CountDownLatch(1), finish = new CountDownLatch(1);
            AtomicInteger waitingPid = new AtomicInteger();
            try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
                Future<?> first = pool.submit(() -> new TransactionTemplate(manager).executeWithoutResult(status -> {
                    probe.locked(key);
                    acquired.countDown(); // The annotated method has returned, but its outer transaction is still open.
                    try {
                        if (!finish.await(15, TimeUnit.SECONDS)) throw new AssertionError("release timed out");
                    } catch (InterruptedException e) {
                        throw new RuntimeException(e);
                    }
                    if (rollback) status.setRollbackOnly();
                }));
                try {
                    assertThat(acquired.await(10, TimeUnit.SECONDS)).isTrue();
                    // Different keys and namespaces must finish while the first transaction still owns its lock.
                    new TransactionTemplate(manager).executeWithoutResult(status -> {
                        jdbc.execute("set local lock_timeout = '2s'");
                        probe.locked(key + "-other");
                        locks.lock(LockNamespace.BLOCK, key);
                    });
                    Future<?> second =
                            pool.submit(() -> new TransactionTemplate(manager).executeWithoutResult(status -> {
                                waitingPid.set(jdbc.queryForObject("select pg_backend_pid()", Integer.class));
                                locks.lock(
                                        LockNamespace.UPLOAD_OWNER,
                                        key); // Proves SpEL and both entry points use the same key.
                            }));
                    await().atMost(Duration.ofSeconds(10))
                            .untilAsserted(() -> assertThat(jdbc.queryForObject(
                                            "select count(*) from pg_stat_activity where pid=? and wait_event_type='Lock' and wait_event='advisory'",
                                            Integer.class,
                                            waitingPid.get()))
                                    .isEqualTo(1));
                    assertThat(second.isDone()).isFalse();
                    finish.countDown();
                    first.get(10, TimeUnit.SECONDS);
                    second.get(10, TimeUnit.SECONDS);
                } finally {
                    finish.countDown();
                }
            }
        }
    }

    @Test
    void reversedOverlappingMultiKeysUseOneCanonicalOrder() throws Exception {
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            CountDownLatch start = new CountDownLatch(1);
            var a = pool.submit(() -> multi(start, List.of("a", "b", "a")));
            var b = pool.submit(() -> multi(start, List.of("b", "a")));
            start.countDown();
            a.get(10, TimeUnit.SECONDS);
            b.get(10, TimeUnit.SECONDS);
        }
    }

    private void multi(CountDownLatch start, List<String> keys) {
        try {
            start.await();
        } catch (InterruptedException e) {
            throw new RuntimeException(e);
        }
        new TransactionTemplate(manager)
                .executeWithoutResult(status -> locks.lockAll(LockNamespace.MESSAGE_USER, keys));
    }
}
