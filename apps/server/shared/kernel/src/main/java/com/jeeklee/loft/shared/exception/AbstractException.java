package com.jeeklee.loft.shared.exception;

/** Base of every expected application error. Create instances through {@link ExceptionCreator}. */
public abstract class AbstractException extends RuntimeException {

    private final ErrorCode errorCode;

    protected AbstractException(ErrorCode errorCode) {
        super(errorCode.getCode() + ": " + errorCode.getMessage());
        this.errorCode = errorCode;
    }

    /** Keeps the underlying failure (e.g. an infra adapter's I/O error) as the cause for logs. */
    protected AbstractException(ErrorCode errorCode, Throwable cause) {
        super(errorCode.getCode() + ": " + errorCode.getMessage(), cause);
        this.errorCode = errorCode;
    }

    public ErrorCode errorCode() {
        return errorCode;
    }
}
