package com.jeeklee.loft.world.domain.exception;

import com.jeeklee.loft.shared.exception.ErrorCode;
import com.jeeklee.loft.shared.exception.ErrorType;

/**
 * Errors of the world BC ({@code WLD-} prefix, docs/NAMING.md). On the socket they are direct replies (seq 0);
 * the HTTP type only categorizes them (rate limiting has no 429 type, so it is BAD_REQUEST).
 */
public enum WorldErrorCode implements ErrorCode {
    WORLD_FULL("WLD-001", "The building is full", ErrorType.CONFLICT),
    NOT_JOINED("WLD-002", "Join the world first", ErrorType.BAD_REQUEST),
    INVALID_CHAT("WLD-003", "A speech bubble must be 1-80 characters", ErrorType.BAD_REQUEST),
    RATE_LIMITED("WLD-004", "Too many messages, slow down", ErrorType.BAD_REQUEST),
    INVALID_EMOTE("WLD-005", "Unknown emote", ErrorType.BAD_REQUEST),
    UNKNOWN_FLOOR("WLD-006", "Unknown floor", ErrorType.NOT_FOUND),
    ALREADY_ON_FLOOR("WLD-007", "Already on that floor", ErrorType.BAD_REQUEST),
    NOT_AT_ELEVATOR("WLD-008", "Walk to the elevator first", ErrorType.BAD_REQUEST),
    UNKNOWN_SEAT("WLD-009", "Unknown seat", ErrorType.NOT_FOUND),
    SEAT_TOO_FAR("WLD-010", "Walk closer to the seat", ErrorType.BAD_REQUEST),
    SEAT_TAKEN("WLD-011", "Someone is already sitting there", ErrorType.CONFLICT);

    private final String code;
    private final String message;
    private final ErrorType type;

    WorldErrorCode(String code, String message, ErrorType type) {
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
