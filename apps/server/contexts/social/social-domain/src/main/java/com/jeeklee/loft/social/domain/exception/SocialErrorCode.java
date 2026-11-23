package com.jeeklee.loft.social.domain.exception;

import com.jeeklee.loft.shared.exception.*;

public enum SocialErrorCode implements ErrorCode {
    INVALID_HANDLE("SOC-001", "닉네임#태그 형식이 올바르지 않아요", ErrorType.BAD_REQUEST),
    USER_NOT_FOUND("SOC-002", "사용자를 찾을 수 없어요", ErrorType.NOT_FOUND),
    REQUESTS_DISABLED("SOC-003", "신청을 받지 않는 사람이에요", ErrorType.FORBIDDEN),
    SELF("SOC-004", "자신에게 신청할 수 없어요", ErrorType.BAD_REQUEST),
    ALREADY_FRIENDS("SOC-005", "이미 친구예요", ErrorType.CONFLICT),
    FRIEND_LIMIT("SOC-006", "친구는 최대 200명이에요", ErrorType.CONFLICT),
    OUTGOING_LIMIT("SOC-007", "보낸 신청은 최대 50개예요", ErrorType.CONFLICT),
    RATE_LIMIT("SOC-008", "친구 신청은 시간당 30회까지 가능해요", ErrorType.TOO_MANY_REQUESTS),
    RELATION_NOT_FOUND("SOC-009", "신청 또는 친구 관계를 찾을 수 없어요", ErrorType.NOT_FOUND),
    NO_STUDIO("SOC-010", "방문할 작업실이 없어요", ErrorType.NOT_FOUND);
    private final String code, message;
    private final ErrorType type;

    SocialErrorCode(String code, String message, ErrorType type) {
        this.code = code;
        this.message = message;
        this.type = type;
    }

    public String code() {
        return code;
    }

    public String message() {
        return message;
    }

    public ErrorType type() {
        return type;
    }
}
