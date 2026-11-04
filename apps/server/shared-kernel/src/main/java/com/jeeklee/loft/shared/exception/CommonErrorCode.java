package com.jeeklee.loft.shared.exception;

/** Errors not owned by any bounded context ({@code COM-} prefix). */
public enum CommonErrorCode implements ErrorCode {
    INVALID_REQUEST("COM-400", "Invalid request", ErrorType.BAD_REQUEST),
    UNAUTHENTICATED("COM-401", "Authentication required", ErrorType.UNAUTHORIZED),
    FORBIDDEN("COM-403", "Access denied", ErrorType.FORBIDDEN),
    NOT_FOUND("COM-404", "Resource not found", ErrorType.NOT_FOUND),
    CONFLICT("COM-409", "Request conflicts with current state", ErrorType.CONFLICT),
    PAYLOAD_TOO_LARGE("COM-413", "Request body too large", ErrorType.PAYLOAD_TOO_LARGE),
    TOO_MANY_REQUESTS("COM-429", "Too many requests, try again later", ErrorType.TOO_MANY_REQUESTS),
    INTERNAL("COM-500", "Unexpected server error", ErrorType.INTERNAL);

    private final String code;
    private final String message;
    private final ErrorType type;

    CommonErrorCode(String code, String message, ErrorType type) {
        this.code = code;
        this.message = message;
        this.type = type;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }

    @Override
    public ErrorType type() {
        return type;
    }
}
