package dev.jeeklee.loft.api.error;

import dev.jeeklee.loft.shared.exception.AbstractException;
import dev.jeeklee.loft.shared.exception.CommonErrorCode;
import dev.jeeklee.loft.shared.exception.ErrorCode;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Maps every exception escaping a controller to an {@link ErrorResponse}. 4xx are logged at warn,
 * 5xx at error. A 5xx body always carries the generic {@code COM-500} message and never the
 * exception's own message or stack trace.
 */
@Slf4j
@RestControllerAdvice
@RequiredArgsConstructor
public class GlobalExceptionHandler {

    private final Clock clock;

    @ExceptionHandler(AbstractException.class)
    ResponseEntity<ErrorResponse> handleApplication(AbstractException e) {
        ErrorCode errorCode = e.errorCode();
        return respond(errorCode.type().status(), errorCode, e);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException e) {
        return respond(400, CommonErrorCode.INVALID_REQUEST, e);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ErrorResponse> handleUnreadable(HttpMessageNotReadableException e) {
        return respond(400, CommonErrorCode.INVALID_REQUEST, e);
    }

    /**
     * Catch-all. Spring MVC's own exceptions (no handler 404, 405, 415, missing parameter...)
     * implement {@link org.springframework.web.ErrorResponse} and already know their status; keep it
     * instead of turning them into 500.
     */
    @ExceptionHandler(Exception.class)
    ResponseEntity<ErrorResponse> handleUnexpected(Exception e) {
        if (e instanceof org.springframework.web.ErrorResponse framework) {
            int status = framework.getStatusCode().value();
            return respond(status, commonCodeFor(status), e);
        }
        return respond(500, CommonErrorCode.INTERNAL, e);
    }

    private ResponseEntity<ErrorResponse> respond(int status, ErrorCode errorCode, Exception e) {
        String message;
        if (status >= 500) {
            log.error("{} {}", errorCode.code(), e.getMessage(), e);
            message = CommonErrorCode.INTERNAL.message();
        } else {
            log.warn("{} {}", errorCode.code(), e.getMessage());
            message = errorCode.message();
        }
        return ResponseEntity.status(status)
                .body(new ErrorResponse(
                        errorCode.code(), message, clock.instant().toString()));
    }

    private static ErrorCode commonCodeFor(int status) {
        return switch (status) {
            case 401 -> CommonErrorCode.UNAUTHENTICATED;
            case 403 -> CommonErrorCode.FORBIDDEN;
            case 404 -> CommonErrorCode.NOT_FOUND;
            case 409 -> CommonErrorCode.CONFLICT;
            default -> status >= 500 ? CommonErrorCode.INTERNAL : CommonErrorCode.INVALID_REQUEST;
        };
    }
}
