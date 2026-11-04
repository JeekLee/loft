package com.jeeklee.loft.support;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Records BC application events ({@code com.jeeklee.loft.<bc>.application.event}) the way real consumers get
 * them: after the publishing transaction committed, never for a rollback. Part of every {@link IntegrationTest}
 * context (no extra cached context, KI-008); emptied after each test by {@link DatabaseCleaner.AfterEachExtension}.
 */
@TestComponent
public class CommittedEventRecorder {

    private final List<Object> events = new CopyOnWriteArrayList<>();

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void on(Object event) {
        if (event.getClass().getPackageName().endsWith(".application.event")) {
            events.add(event);
        }
    }

    public List<Object> events() {
        return List.copyOf(events);
    }

    public void clear() {
        events.clear();
    }
}
