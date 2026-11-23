package com.jeeklee.loft.bulletin.domain.exception;

import com.jeeklee.loft.shared.exception.ErrorCode;
import com.jeeklee.loft.shared.exception.ErrorType;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum BulletinErrorCode implements ErrorCode {
    INVALID_TITLE("BLT-001", "Notice title must be 1-60 code points"),
    INVALID_BODY("BLT-002", "Notice body must be 1-2000 code points");
    private final String code;
    private final String message;

    @Override
    public ErrorType getType() {
        return ErrorType.BAD_REQUEST;
    }
}
