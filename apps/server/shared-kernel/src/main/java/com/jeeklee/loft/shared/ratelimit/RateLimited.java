package com.jeeklee.loft.shared.ratelimit;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Limits how often one logged-in user may call an HTTP endpoint (ruling R11): at most {@link #permits()} calls in any
 * sliding window of {@link #windowSeconds()} seconds. Over it the call is refused with {@code 429 COM-429} and a
 * {@code Retry-After} header before the handler runs.
 *
 * <p>Calls are counted per user and {@link #key()}: endpoints that name the same key share one budget (e.g. adding
 * and removing a block), so they must also declare the same permits and window. Every call that reaches the handler
 * counts, failed ones included; a call refused by the security chain (401, CSRF 403, onboarding 403) does not.
 *
 * <p>A plain annotation so every BC's web layer can use it (shared kernel: JDK only). The enforcement lives in the
 * composition root ({@code com.jeeklee.loft.api.config.RateLimitInterceptor}).
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface RateLimited {

    /** Budget name, e.g. {@code "nickname"}; endpoints with the same key share one budget per user. */
    String key();

    /** Calls allowed in one window. */
    int permits();

    /** Window length in seconds. */
    long windowSeconds();
}
