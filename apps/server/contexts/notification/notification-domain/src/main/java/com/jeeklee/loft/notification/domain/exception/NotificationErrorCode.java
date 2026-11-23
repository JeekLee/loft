package com.jeeklee.loft.notification.domain.exception;

import com.jeeklee.loft.shared.exception.*;

public enum NotificationErrorCode implements ErrorCode {
    INVALID_IDS("NTF-001", "읽음 처리할 알림은 1개 이상 100개 이하여야 해요"),
    INVALID_PAGING("NTF-002", "알림 페이지 요청이 올바르지 않아요"),
    INVALID_PREFERENCES("NTF-003", "알림 설정 요청이 올바르지 않아요");
    private final String code, message;

    NotificationErrorCode(String code, String message) {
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
