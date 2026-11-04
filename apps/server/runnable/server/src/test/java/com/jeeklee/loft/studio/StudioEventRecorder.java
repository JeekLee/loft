package com.jeeklee.loft.studio;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** Records studio events the way real consumers get them: after the publishing transaction committed. */
@TestComponent
public class StudioEventRecorder {

    private static final String STUDIO_EVENTS = "com.jeeklee.loft.studio.application.event";

    private final List<Object> events = new CopyOnWriteArrayList<>();

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void on(Object event) {
        if (event.getClass().getPackageName().equals(STUDIO_EVENTS)) {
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
