package com.jeeklee.loft.api.error;

import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ErrorCode;
import com.jeeklee.loft.shared.support.security.handler.ErrorResponseAccessDeniedHandler;
import com.jeeklee.loft.shared.support.security.handler.ErrorResponseAuthenticationEntryPoint;
import java.time.Clock;
import lombok.extern.slf4j.Slf4j;

/**
 * The one place that turns an error into an {@link ErrorResponse} and logs it, shared by the MVC
 * handler ({@link GlobalExceptionHandler}) and the security filter chain handlers ({@link
 * ErrorResponseAuthenticationEntryPoint}, {@link ErrorResponseAccessDeniedHandler}). 4xx are logged
 * at warn without a stack trace (429 at debug: refused calls can come in floods), 5xx at error with it. A 5xx body always carries the generic
 * {@code COM-500} message.
 */
@Slf4j
final class ErrorResponses {

    private ErrorResponses() {}

    static ErrorResponse logAndBuild(Clock clock, int status, ErrorCode errorCode, Exception e) {
        String message;
        if (status >= 500) {
            log.error("{} {}", errorCode.getCode(), e.getMessage(), e);
            message = CommonErrorCode.INTERNAL.getMessage();
        } else if (status == 429) {
            // One line per refused call would let an abusive client flood the log (V3 review m6).
            log.debug("{} {}", errorCode.getCode(), e.getMessage());
            message = errorCode.getMessage();
        } else {
            log.warn("{} {}", errorCode.getCode(), e.getMessage());
            message = errorCode.getMessage();
        }
        return new ErrorResponse(errorCode.getCode(), message, clock.instant().toString());
    }
}
