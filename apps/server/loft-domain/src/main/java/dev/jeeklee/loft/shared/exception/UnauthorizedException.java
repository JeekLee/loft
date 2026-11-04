package dev.jeeklee.loft.shared.exception;

/** Error of type {@link ErrorType#UNAUTHORIZED}. */
public class UnauthorizedException extends AbstractException {

    public UnauthorizedException(ErrorCode errorCode) {
        super(errorCode);
    }
}
