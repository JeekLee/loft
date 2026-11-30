package com.jeeklee.loft.shared.support.security.exception;

import com.jeeklee.loft.shared.exception.*;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum SecurityErrorCode implements ErrorCode {
    PERMISSION_REQUIRED("SEC-001", "Permission required", ErrorType.FORBIDDEN),
    ACCESS_TOKEN_NOT_FOUND("SEC-901", "Access token required", ErrorType.UNAUTHORIZED),
    ACCESS_TOKEN_INVALID("SEC-902", "Invalid access token", ErrorType.UNAUTHORIZED),
    ACCESS_TOKEN_EXPIRED("SEC-903", "Access token expired", ErrorType.UNAUTHORIZED),
    REFRESH_TOKEN_NOT_FOUND("SEC-904", "Refresh token required", ErrorType.UNAUTHORIZED),
    REFRESH_TOKEN_INVALID("SEC-905", "Invalid refresh token", ErrorType.UNAUTHORIZED),
    REFRESH_TOKEN_EXPIRED("SEC-906", "Refresh token expired", ErrorType.UNAUTHORIZED),
    TEMP_TOKEN_NOT_FOUND("SEC-907", "Temporary token required", ErrorType.UNAUTHORIZED),
    TEMP_TOKEN_INVALID("SEC-908", "Invalid temporary token", ErrorType.UNAUTHORIZED),
    TEMP_TOKEN_EXPIRED("SEC-909", "Temporary token expired", ErrorType.UNAUTHORIZED);
    private final String code;
    private final String message;
    private final ErrorType type;
}
