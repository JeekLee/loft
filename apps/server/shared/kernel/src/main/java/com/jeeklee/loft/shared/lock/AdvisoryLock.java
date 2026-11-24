package com.jeeklee.loft.shared.lock;

import java.lang.annotation.*;

/** Acquires a transaction-scoped lock before a public transactional method. Key is a SpEL expression. */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface AdvisoryLock {
    LockNamespace namespace();

    String key();
}
