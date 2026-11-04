package dev.jeeklee.loft.shared.exception;

/** Error of type {@link ErrorType#NOT_FOUND}. */
public class NotFoundException extends AbstractException {

    public NotFoundException(ErrorCode errorCode) {
        super(errorCode);
    }

    public NotFoundException(ErrorCode errorCode, Throwable cause) {
        super(errorCode, cause);
    }
}
