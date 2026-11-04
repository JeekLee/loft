package dev.jeeklee.loft.shared.exception;

/** Base of every expected application error. Create instances through {@link ExceptionCreator}. */
public abstract class AbstractException extends RuntimeException {

    private final ErrorCode errorCode;

    protected AbstractException(ErrorCode errorCode) {
        super(errorCode.code() + ": " + errorCode.message());
        this.errorCode = errorCode;
    }

    public ErrorCode errorCode() {
        return errorCode;
    }
}
