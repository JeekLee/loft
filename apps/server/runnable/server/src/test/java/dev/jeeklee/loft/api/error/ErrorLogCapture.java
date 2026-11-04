package dev.jeeklee.loft.api.error;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.util.List;
import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.slf4j.LoggerFactory;

/**
 * Captures what {@link ErrorResponses} logs during a test and keeps it off the console (additivity
 * off), so error-path tests can assert the level without printing stack traces.
 */
final class ErrorLogCapture implements BeforeEachCallback, AfterEachCallback {

    private final Logger logger = (Logger) LoggerFactory.getLogger(ErrorResponses.class);
    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

    @Override
    public void beforeEach(ExtensionContext context) {
        appender.list.clear();
        appender.start();
        logger.addAppender(appender);
        logger.setAdditive(false);
    }

    @Override
    public void afterEach(ExtensionContext context) {
        logger.detachAppender(appender);
        logger.setAdditive(true);
        appender.stop();
    }

    List<ILoggingEvent> events() {
        return List.copyOf(appender.list);
    }

    /** The single event logged so far; fails if there is not exactly one. */
    ILoggingEvent single() {
        List<ILoggingEvent> events = events();
        if (events.size() != 1) {
            throw new AssertionError("expected exactly one error log, got " + events.size() + ": " + events);
        }
        return events.get(0);
    }

    static boolean hasStackTrace(ILoggingEvent event) {
        return event.getThrowableProxy() != null;
    }
}
