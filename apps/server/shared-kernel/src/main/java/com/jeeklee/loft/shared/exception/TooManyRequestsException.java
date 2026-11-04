package com.jeeklee.loft.shared.exception;

import java.time.Duration;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * Error of type {@link ErrorType#TOO_MANY_REQUESTS} (HTTP 429). May carry how long the caller should wait, which the
 * error handler sends as {@code Retry-After} (the HTTP rate limits, {@code COM-429}); build one with {@link
 * ExceptionCreator#tooManyRequests}. Without it (e.g. {@code STU-004}) the answer has no {@code Retry-After}.
 */
public class TooManyRequestsException extends AbstractException {

    private final @Nullable Duration retryAfter;

    public TooManyRequestsException(ErrorCode errorCode) {
        super(errorCode);
        this.retryAfter = null;
    }

    public TooManyRequestsException(ErrorCode errorCode, Throwable cause) {
        super(errorCode, cause);
        this.retryAfter = null;
    }

    public TooManyRequestsException(ErrorCode errorCode, Duration retryAfter) {
        super(errorCode);
        this.retryAfter = retryAfter;
    }

    /** How long to wait before trying again; empty when unknown. */
    public Optional<Duration> retryAfter() {
        return Optional.ofNullable(retryAfter);
    }
}
