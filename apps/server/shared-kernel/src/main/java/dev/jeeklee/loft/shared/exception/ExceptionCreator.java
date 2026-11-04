package dev.jeeklee.loft.shared.exception;

/** Builds the exception subclass that matches an error code's {@link ErrorType}. */
public final class ExceptionCreator {

    private ExceptionCreator() {}

    public static AbstractException create(ErrorCode code) {
        return switch (code.type()) {
            case BAD_REQUEST -> new BadRequestException(code);
            case UNAUTHORIZED -> new UnauthorizedException(code);
            case FORBIDDEN -> new ForbiddenException(code);
            case NOT_FOUND -> new NotFoundException(code);
            case CONFLICT -> new ConflictException(code);
            case INTERNAL -> new InternalServerException(code);
        };
    }
}
