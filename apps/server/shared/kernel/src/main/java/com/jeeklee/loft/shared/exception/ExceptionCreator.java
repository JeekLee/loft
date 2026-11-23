package com.jeeklee.loft.shared.exception;

import java.time.Duration;

/** Builds the exception subclass that matches an error code's {@link ErrorType}. */
public final class ExceptionCreator {

    private ExceptionCreator() {}

    public static AbstractException create(ErrorCode code) {
        return switch (code.getType()) {
            case BAD_REQUEST -> new BadRequestException(code);
            case UNAUTHORIZED -> new UnauthorizedException(code);
            case FORBIDDEN -> new ForbiddenException(code);
            case NOT_FOUND -> new NotFoundException(code);
            case CONFLICT -> new ConflictException(code);
            case PAYLOAD_TOO_LARGE -> new PayloadTooLargeException(code);
            case TOO_MANY_REQUESTS -> new TooManyRequestsException(code);
            case INTERNAL -> new InternalServerException(code);
            case SERVICE_UNAVAILABLE -> new ServiceUnavailableException(code);
        };
    }

    /**
     * A {@link ErrorType#TOO_MANY_REQUESTS} error telling the client when to try again (the {@code Retry-After}
     * response header).
     */
    public static TooManyRequestsException tooManyRequests(ErrorCode code, Duration retryAfter) {
        if (code.getType() != ErrorType.TOO_MANY_REQUESTS) {
            throw new IllegalArgumentException(code.getCode() + " is not a TOO_MANY_REQUESTS code");
        }
        return new TooManyRequestsException(code, retryAfter);
    }

    /** Same as {@link #create(ErrorCode)}, keeping {@code cause} (wrapping an infra failure). */
    public static AbstractException create(ErrorCode code, Throwable cause) {
        return switch (code.getType()) {
            case BAD_REQUEST -> new BadRequestException(code, cause);
            case UNAUTHORIZED -> new UnauthorizedException(code, cause);
            case FORBIDDEN -> new ForbiddenException(code, cause);
            case NOT_FOUND -> new NotFoundException(code, cause);
            case CONFLICT -> new ConflictException(code, cause);
            case PAYLOAD_TOO_LARGE -> new PayloadTooLargeException(code, cause);
            case TOO_MANY_REQUESTS -> new TooManyRequestsException(code, cause);
            case INTERNAL -> new InternalServerException(code, cause);
            case SERVICE_UNAVAILABLE -> new ServiceUnavailableException(code, cause);
        };
    }
}
