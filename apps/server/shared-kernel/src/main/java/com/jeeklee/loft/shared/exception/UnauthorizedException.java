package com.jeeklee.loft.shared.exception;

/** Error of type {@link ErrorType#UNAUTHORIZED}. */
public class UnauthorizedException extends AbstractException {

    public UnauthorizedException(ErrorCode errorCode) {
        super(errorCode);
    }

    public UnauthorizedException(ErrorCode errorCode, Throwable cause) {
        super(errorCode, cause);
    }
}
