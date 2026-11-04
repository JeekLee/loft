package com.jeeklee.loft.moderation.application.support;

import java.util.ArrayList;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;

/** Keeps every published event. */
public final class RecordingEvents implements ApplicationEventPublisher {

    private final List<Object> events = new ArrayList<>();

    @Override
    public void publishEvent(Object event) {
        events.add(event);
    }

    public List<Object> events() {
        return events;
    }
}
