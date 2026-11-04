package com.jeeklee.loft.shared.exception;

/** Error of type {@link ErrorType#TOO_MANY_REQUESTS}. */
public class TooManyRequestsException extends AbstractException {

    public TooManyRequestsException(ErrorCode errorCode) {
        super(errorCode);
    }

    public TooManyRequestsException(ErrorCode errorCode, Throwable cause) {
        super(errorCode, cause);
    }
}
