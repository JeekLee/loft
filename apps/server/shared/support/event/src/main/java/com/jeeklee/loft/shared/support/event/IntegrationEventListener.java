package com.jeeklee.loft.shared.support.event;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface IntegrationEventListener {
    String value();

    String consumer();

    /** Stable durable ordering domain spanning several named consumers; empty preserves per-consumer FIFO. */
    String group() default "";

    int schemaVersion() default 1;
    /** Best-effort dependencies only; all must listen to this same name/version. */
    String[] after() default {};
}
