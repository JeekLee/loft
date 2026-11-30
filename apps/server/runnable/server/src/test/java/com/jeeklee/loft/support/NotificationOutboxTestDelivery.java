package com.jeeklee.loft.support;

import static org.awaitility.Awaitility.await;

import com.jeeklee.loft.shared.support.event.EventStore;
import java.time.Duration;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.extension.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/** A real delivery loop scoped to one IT, stopped before DatabaseCleaner can TRUNCATE. No production dispatcher. */
public class NotificationOutboxTestDelivery implements BeforeEachCallback, AfterEachCallback {
    private ScheduledExecutorService executor;
    private final AtomicReference<Throwable> failure = new AtomicReference<>();
    private static final ThreadLocal<NotificationOutboxTestDelivery> CURRENT = new ThreadLocal<>();

    @Override
    public void beforeEach(ExtensionContext context) {
        var store = SpringExtension.getApplicationContext(context).getBean(EventStore.class);
        store.registerConsumers();
        failure.set(null);
        executor = Executors.newSingleThreadScheduledExecutor();
        CURRENT.set(this);
        var unused = executor.scheduleWithFixedDelay(
                () -> {
                    try {
                        for (var claim : store.claim()) store.deliver(claim);
                    } catch (Throwable e) {
                        failure.compareAndSet(null, e);
                    }
                },
                0,
                10,
                TimeUnit.MILLISECONDS);
    }

    public static void awaitSettled(JdbcTemplate jdbc) {
        var current = CURRENT.get();
        await().atMost(Duration.ofSeconds(20)).until(() -> {
            if (current != null && current.failure.get() != null) throw new AssertionError(current.failure.get());
            return jdbc.queryForObject(
                            "SELECT count(*) FROM loft.integration_event_delivery WHERE consumer_id LIKE 'notification.%' AND status <> 'COMPLETED'",
                            Long.class)
                    == 0;
        });
        if (current != null)
            try {
                // Completion commits before notification afterCommit pushes finish; wait for that delivery too.
                current.executor.submit(() -> {}).get(20, TimeUnit.SECONDS);
            } catch (Exception e) {
                throw new AssertionError(e);
            }
    }

    @Override
    public void afterEach(ExtensionContext context) throws Exception {
        CURRENT.remove();
        executor.shutdown();
        if (!executor.awaitTermination(30, TimeUnit.SECONDS)) {
            executor.shutdownNow();
            throw new AssertionError("Notification delivery did not stop before database cleanup");
        }
        if (failure.get() != null) throw new AssertionError(failure.get());
    }
}
