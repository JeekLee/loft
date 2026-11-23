package com.jeeklee.loft.world.domain.exception;

import com.jeeklee.loft.shared.exception.ErrorCode;
import com.jeeklee.loft.shared.exception.ErrorType;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * Why the world refused to let someone into or out of a studio ({@code STU-} codes of the M4 plan, docs/NAMING.md).
 * The world owns these refusals because it decides entry (position, capacity, lock); the studio BC owns the other
 * {@code STU-} codes. STU-004 is the studio BC's attempt limit, reported by the actor when the password check came
 * back rate limited. On the socket they are direct replies (seq 0). Messages never contain a password.
 */
@Getter
@RequiredArgsConstructor
public enum StudioEntryError implements ErrorCode {
    ENTRY_BANNED("STU-024", "Studio entry is temporarily banned", ErrorType.FORBIDDEN),
    INVALID_KICK("STU-025", "This studio kick is not allowed", ErrorType.FORBIDDEN),
    INVALID_BAN_MINUTES("STU-026", "Ban minutes must be 0, 10, 30 or 60", ErrorType.BAD_REQUEST),
    KICK_RATE_LIMITED("STU-027", "Too many studio kicks", ErrorType.TOO_MANY_REQUESTS),

    STUDIO_FULL("STU-001", "The studio is full (8 people)", ErrorType.CONFLICT),
    PASSWORD_REQUIRED("STU-002", "The studio is locked, enter its password", ErrorType.FORBIDDEN),
    WRONG_PASSWORD("STU-003", "Wrong studio password", ErrorType.FORBIDDEN),
    TOO_MANY_ATTEMPTS("STU-004", "Too many password attempts, try again later", ErrorType.TOO_MANY_REQUESTS),
    UNKNOWN_STUDIO("STU-005", "No studio behind that door", ErrorType.NOT_FOUND),
    TOO_FAR_FROM_DOOR("STU-006", "Walk to the door first", ErrorType.BAD_REQUEST),
    WRONG_PLACE("STU-007", "Not inside a studio, or already inside it", ErrorType.BAD_REQUEST);

    private final String code;
    private final String message;
    private final ErrorType type;
}
