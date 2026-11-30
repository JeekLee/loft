package com.jeeklee.loft.identity.application.enums;

import com.jeeklee.loft.shared.exception.*;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum AuthErrorCode implements ErrorCode {
    REFRESH_INVALID("IDN-901", "Refresh token invalid", ErrorType.UNAUTHORIZED),
    REFRESH_VERSION_MISMATCH("IDN-901", "Refresh token invalid", ErrorType.UNAUTHORIZED),
    REFRESH_EXPIRED("IDN-902", "Refresh family expired", ErrorType.UNAUTHORIZED),
    REFRESH_RACE("IDN-903", "Refresh already in progress", ErrorType.CONFLICT),
    REFRESH_REUSED("IDN-904", "Refresh token reused", ErrorType.UNAUTHORIZED),
    AUTH_UNAVAILABLE("IDN-905", "Authentication temporarily unavailable", ErrorType.SERVICE_UNAVAILABLE);
    private final String code;
    private final String message;
    private final ErrorType type;
}
