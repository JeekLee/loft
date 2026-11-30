package com.jeeklee.loft.shared.support.security.jwt;

import com.jeeklee.loft.shared.support.security.exception.SecurityErrorCode;

public enum TokenKind {
    ACCESS(
            "at+jwt",
            SecurityErrorCode.ACCESS_TOKEN_NOT_FOUND,
            SecurityErrorCode.ACCESS_TOKEN_INVALID,
            SecurityErrorCode.ACCESS_TOKEN_EXPIRED),
    TEMP(
            "temp+jwt",
            SecurityErrorCode.TEMP_TOKEN_NOT_FOUND,
            SecurityErrorCode.TEMP_TOKEN_INVALID,
            SecurityErrorCode.TEMP_TOKEN_EXPIRED);
    private final String type;
    private final SecurityErrorCode missing, invalid, expired;

    TokenKind(String type, SecurityErrorCode missing, SecurityErrorCode invalid, SecurityErrorCode expired) {
        this.type = type;
        this.missing = missing;
        this.invalid = invalid;
        this.expired = expired;
    }

    public String type() {
        return type;
    }

    public SecurityErrorCode missing() {
        return missing;
    }

    public SecurityErrorCode invalid() {
        return invalid;
    }

    public SecurityErrorCode expired() {
        return expired;
    }
}
