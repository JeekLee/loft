package com.jeeklee.loft.identity.domain.exception;

import com.jeeklee.loft.shared.exception.ErrorCode;
import com.jeeklee.loft.shared.exception.ErrorType;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** Errors of the identity BC ({@code IDN-} prefix). Messages are client-safe. */
@Getter
@RequiredArgsConstructor
public enum IdentityErrorCode implements ErrorCode {
    INVALID_NICKNAME(
            "IDN-001",
            "Nickname must be 2-12 characters of Hangul, letters, digits, '_' or inner spaces",
            ErrorType.BAD_REQUEST),
    RESERVED_NICKNAME("IDN-002", "Nickname is reserved", ErrorType.BAD_REQUEST),
    NICKNAME_TAGS_EXHAUSTED("IDN-003", "No tag is left for this nickname", ErrorType.CONFLICT),
    ONBOARDING_REQUIRED("IDN-004", "Finish onboarding first (nickname and avatar)", ErrorType.FORBIDDEN),
    USER_NOT_FOUND("IDN-005", "User not found", ErrorType.NOT_FOUND),
    UNKNOWN_AVATAR_OPTION("IDN-006", "Unknown avatar option", ErrorType.BAD_REQUEST);

    private final String code;
    private final String message;
    private final ErrorType type;
}
