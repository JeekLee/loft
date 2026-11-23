package com.jeeklee.loft.shared.exception;

/** Error of type {@link ErrorType#PAYLOAD_TOO_LARGE}. */
public class PayloadTooLargeException extends AbstractException {

    public PayloadTooLargeException(ErrorCode errorCode) {
        super(errorCode);
    }

    public PayloadTooLargeException(ErrorCode errorCode, Throwable cause) {
        super(errorCode, cause);
    }
}
