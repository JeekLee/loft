package com.jeeklee.loft.moderation.domain.exception;

import com.jeeklee.loft.shared.exception.ErrorCode;
import com.jeeklee.loft.shared.exception.ErrorType;

/** Errors of the moderation BC ({@code MOD-} prefix, ruling R7). Messages are client-safe. */
public enum ModerationErrorCode implements ErrorCode {
    CANNOT_BLOCK_SELF("MOD-001", "You cannot block yourself", ErrorType.BAD_REQUEST),
    USER_NOT_FOUND("MOD-002", "User not found", ErrorType.NOT_FOUND),
    BLOCK_LIMIT_REACHED("MOD-003", "You can block at most 200 people", ErrorType.CONFLICT),
    CANNOT_REPORT_SELF("MOD-004", "You cannot report yourself", ErrorType.BAD_REQUEST),
    REPORT_DETAIL_REQUIRED("MOD-005", "Describe the problem when the reason is OTHER", ErrorType.BAD_REQUEST),
    REPORT_DETAIL_TOO_LONG("MOD-006", "Report detail must be at most 500 characters", ErrorType.BAD_REQUEST),
    INVALID_CURSOR("MOD-007", "Invalid cursor", ErrorType.BAD_REQUEST),
    DOOR_PHOTO_NOT_FOUND("MOD-008", "Reportable door photo not found", ErrorType.NOT_FOUND),
    INVALID_REPORT_SUBJECT("MOD-009", "Invalid report subject", ErrorType.BAD_REQUEST);

    private final String code;
    private final String message;
    private final ErrorType type;

    ModerationErrorCode(String code, String message, ErrorType type) {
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
