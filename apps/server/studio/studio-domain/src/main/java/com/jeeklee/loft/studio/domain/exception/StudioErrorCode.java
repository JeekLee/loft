package com.jeeklee.loft.studio.domain.exception;

import com.jeeklee.loft.shared.exception.ErrorCode;
import com.jeeklee.loft.shared.exception.ErrorType;

/**
 * Errors of the studio BC ({@code STU-} prefix, plan table in {@code docs/superpowers/plans/2026-11-05-m4-studios.md}).
 * Later units add their codes (STU-001/002/003/005/006/007). Messages are client-safe and never carry a password.
 */
public enum StudioErrorCode implements ErrorCode {
    PASSWORD_ATTEMPTS_EXCEEDED(
            "STU-004", "Too many wrong passwords for this studio; try again later", ErrorType.TOO_MANY_REQUESTS),
    ALREADY_HAS_STUDIO_OR_APPLICATION(
            "STU-008", "You already have a studio or a pending application", ErrorType.CONFLICT),
    INVALID_STUDIO_NAME("STU-009", "Studio name must be 1-20 characters on one line", ErrorType.BAD_REQUEST),
    INVALID_STUDIO_INTRO("STU-010", "Studio introduction must be at most 200 characters", ErrorType.BAD_REQUEST),
    INVALID_PASSWORD("STU-011", "Studio password must be 4-32 characters", ErrorType.BAD_REQUEST),
    NOT_STUDIO_OWNER("STU-012", "You do not own a studio", ErrorType.FORBIDDEN),
    INVALID_STATE("STU-013", "The application or studio is not in a state that allows this", ErrorType.CONFLICT),
    INVALID_REASON("STU-014", "Reason must be 1-200 characters", ErrorType.BAD_REQUEST);

    private final String code;
    private final String message;
    private final ErrorType type;

    StudioErrorCode(String code, String message, ErrorType type) {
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
