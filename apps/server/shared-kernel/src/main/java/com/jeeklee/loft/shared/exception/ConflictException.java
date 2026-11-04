package com.jeeklee.loft.shared.exception;

/** Error of type {@link ErrorType#CONFLICT}. */
public class ConflictException extends AbstractException {

    public ConflictException(ErrorCode errorCode) {
        super(errorCode);
    }

    public ConflictException(ErrorCode errorCode, Throwable cause) {
        super(errorCode, cause);
    }
}
