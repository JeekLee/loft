package com.jeeklee.loft.shared.exception;

/**
 * An error a bounded context can raise. Each BC defines {@code enum XxxErrorCode implements ErrorCode}
 * with codes formatted {@code <BC 3 letters>-<3 digits>} (see docs/NAMING.md) and throws them with
 * {@link ExceptionCreator#create(ErrorCode)}.
 */
public interface ErrorCode {

    String getCode();

    /** Client-safe message. Never include internal details. */
    String getMessage();

    ErrorType getType();
}
