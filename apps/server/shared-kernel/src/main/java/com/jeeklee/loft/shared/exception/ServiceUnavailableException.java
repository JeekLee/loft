package com.jeeklee.loft.shared.exception;

/** Error of type {@link ErrorType#SERVICE_UNAVAILABLE}: an outside service was unreachable; retrying may work. */
public class ServiceUnavailableException extends AbstractException {

    public ServiceUnavailableException(ErrorCode errorCode) {
        super(errorCode);
    }

    public ServiceUnavailableException(ErrorCode errorCode, Throwable cause) {
        super(errorCode, cause);
    }
}
