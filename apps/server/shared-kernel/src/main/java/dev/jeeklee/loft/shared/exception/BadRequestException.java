package dev.jeeklee.loft.shared.exception;

/** Error of type {@link ErrorType#BAD_REQUEST}. */
public class BadRequestException extends AbstractException {

    public BadRequestException(ErrorCode errorCode) {
        super(errorCode);
    }

    public BadRequestException(ErrorCode errorCode, Throwable cause) {
        super(errorCode, cause);
    }
}
