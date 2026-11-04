package dev.jeeklee.loft.shared.exception;

/** Error of type {@link ErrorType#CONFLICT}. */
public class ConflictException extends AbstractException {

    public ConflictException(ErrorCode errorCode) {
        super(errorCode);
    }
}
