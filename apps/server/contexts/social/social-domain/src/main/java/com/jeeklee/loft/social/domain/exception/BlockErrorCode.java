package com.jeeklee.loft.social.domain.exception;

import com.jeeklee.loft.shared.exception.ErrorCode;
import com.jeeklee.loft.shared.exception.ErrorType;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** Frozen wire errors for user blocking ({@code MOD-} prefix, ruling R7). Messages are client-safe. */
@Getter
@RequiredArgsConstructor
public enum BlockErrorCode implements ErrorCode {
    CANNOT_BLOCK_SELF("MOD-001", "You cannot block yourself", ErrorType.BAD_REQUEST),
    USER_NOT_FOUND("MOD-002", "User not found", ErrorType.NOT_FOUND),
    BLOCK_LIMIT_REACHED("MOD-003", "You can block at most 200 people", ErrorType.CONFLICT);
    private final String code;
    private final String message;
    private final ErrorType type;
}
