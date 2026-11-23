package com.jeeklee.loft.bulletin.domain.exception;

import com.jeeklee.loft.shared.exception.ErrorCode;
import com.jeeklee.loft.shared.exception.ErrorType;

public enum BulletinErrorCode implements ErrorCode {
    INVALID_TITLE("BLT-001", "Notice title must be 1-60 code points"),
    INVALID_BODY("BLT-002", "Notice body must be 1-2000 code points");
    private final String code;
    private final String message;

    BulletinErrorCode(String code, String message) {
        this.code = code;
        this.message = message;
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
        return ErrorType.BAD_REQUEST;
    }
}
