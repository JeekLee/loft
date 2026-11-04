package dev.jeeklee.loft.shared.exception;

/** Error of type {@link ErrorType#INTERNAL}. */
public class InternalServerException extends AbstractException {

    public InternalServerException(ErrorCode errorCode) {
        super(errorCode);
    }

    public InternalServerException(ErrorCode errorCode, Throwable cause) {
        super(errorCode, cause);
    }
}
