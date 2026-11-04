package dev.jeeklee.loft.shared.exception;

/** Error of type {@link ErrorType#FORBIDDEN}. */
public class ForbiddenException extends AbstractException {

    public ForbiddenException(ErrorCode errorCode) {
        super(errorCode);
    }
}
