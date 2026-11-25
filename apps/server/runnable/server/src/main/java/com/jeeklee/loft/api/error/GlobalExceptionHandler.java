package com.jeeklee.loft.api.error;

import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ErrorCode;
import com.jeeklee.loft.shared.exception.TooManyRequestsException;
import com.jeeklee.loft.shared.support.security.handler.ErrorResponseAccessDeniedHandler;
import com.jeeklee.loft.shared.support.security.handler.ErrorResponseAuthenticationEntryPoint;
import java.time.Clock;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.TypeMismatchException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationTrustResolver;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Maps every exception escaping a controller to an {@link ErrorResponse}. 4xx are logged at warn,
 * 5xx at error. A 5xx body always carries the generic {@code COM-500} message and never the
 * exception's own message or stack trace.
 *
 * <p>Only covers MVC dispatch. Errors raised in the security filter chain go through {@link
 * ErrorResponseAuthenticationEntryPoint} and {@link ErrorResponseAccessDeniedHandler} instead.
 */
@RestControllerAdvice
@RequiredArgsConstructor
public class GlobalExceptionHandler {

    private final Clock clock;
    private final AuthenticationTrustResolver trustResolver = new AuthenticationTrustResolverImpl();

    @ExceptionHandler(AbstractException.class)
    ResponseEntity<ErrorResponse> handleApplication(AbstractException e) {
        ErrorCode errorCode = e.errorCode();
        return respond(errorCode.getType().status(), errorCode, e);
    }

    /** {@code 429} with {@code Retry-After} in whole seconds, rounded up (at least 1) when the wait is known. */
    @ExceptionHandler(TooManyRequestsException.class)
    ResponseEntity<ErrorResponse> handleTooManyRequests(TooManyRequestsException e) {
        ErrorCode errorCode = e.errorCode();
        ResponseEntity.BodyBuilder response =
                ResponseEntity.status(errorCode.getType().status());
        e.retryAfter()
                .ifPresent(wait -> response.header(HttpHeaders.RETRY_AFTER, Long.toString(retryAfterSeconds(wait))));
        return response.body(
                ErrorResponses.logAndBuild(clock, errorCode.getType().status(), errorCode, e));
    }

    static long retryAfterSeconds(Duration wait) {
        long millis = Math.max(wait.toMillis(), 1);
        return (millis + 999) / 1000;
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException e) {
        return respond(400, CommonErrorCode.INVALID_REQUEST, e);
    }

    /** A query or path value that does not convert to the parameter's type (e.g. {@code ?limit=x}). */
    @ExceptionHandler(TypeMismatchException.class)
    ResponseEntity<ErrorResponse> handleTypeMismatch(TypeMismatchException e) {
        return respond(400, CommonErrorCode.INVALID_REQUEST, e);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ErrorResponse> handleUnreadable(HttpMessageNotReadableException e) {
        return respond(400, CommonErrorCode.INVALID_REQUEST, e);
    }

    /** Method security ({@code @PreAuthorize}) or a controller rejecting an unauthenticated caller. */
    @ExceptionHandler(AuthenticationException.class)
    ResponseEntity<ErrorResponse> handleAuthentication(AuthenticationException e) {
        return respond(401, CommonErrorCode.UNAUTHENTICATED, e);
    }

    /**
     * Method security or a controller denying the caller: {@code 403} for a logged-in caller, but {@code 401}
     * for an anonymous one (or none at all), who needs to log in rather than lacking a permission.
     */
    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ErrorResponse> handleAccessDenied(AccessDeniedException e) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || trustResolver.isAnonymous(authentication)) {
            return respond(401, CommonErrorCode.UNAUTHENTICATED, e);
        }
        return respond(403, CommonErrorCode.FORBIDDEN, e);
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
        return ResponseEntity.status(status).body(ErrorResponses.logAndBuild(clock, status, errorCode, e));
    }

    private static ErrorCode commonCodeFor(int status) {
        return switch (status) {
            case 401 -> CommonErrorCode.UNAUTHENTICATED;
            case 403 -> CommonErrorCode.FORBIDDEN;
            case 404 -> CommonErrorCode.NOT_FOUND;
            case 409 -> CommonErrorCode.CONFLICT;
            // A multipart body over spring.servlet.multipart.* (MaxUploadSizeExceededException).
            case 413 -> CommonErrorCode.PAYLOAD_TOO_LARGE;
            case 429 -> CommonErrorCode.TOO_MANY_REQUESTS;
            default -> status >= 500 ? CommonErrorCode.INTERNAL : CommonErrorCode.INVALID_REQUEST;
        };
    }
}
