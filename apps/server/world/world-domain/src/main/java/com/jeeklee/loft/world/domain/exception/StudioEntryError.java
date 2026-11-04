package com.jeeklee.loft.world.domain.exception;

import com.jeeklee.loft.shared.exception.ErrorCode;
import com.jeeklee.loft.shared.exception.ErrorType;

/**
 * Why the world refused to let someone into or out of a studio ({@code STU-} codes of the M4 plan, docs/NAMING.md).
 * The world owns these refusals because it decides entry (position, capacity, lock); the studio BC owns the other
 * {@code STU-} codes. STU-004 is the studio BC's attempt limit, reported by the actor when the password check came
 * back rate limited. On the socket they are direct replies (seq 0). Messages never contain a password.
 */
public enum StudioEntryError implements ErrorCode {
    STUDIO_FULL("STU-001", "The studio is full (8 people)", ErrorType.CONFLICT),
    PASSWORD_REQUIRED("STU-002", "The studio is locked, enter its password", ErrorType.FORBIDDEN),
    WRONG_PASSWORD("STU-003", "Wrong studio password", ErrorType.FORBIDDEN),
    /** HTTP 429 in the plan; the shared kernel has no 429 type yet, so (like WLD-004) it categorizes as 400. */
    TOO_MANY_ATTEMPTS("STU-004", "Too many password attempts, try again later", ErrorType.BAD_REQUEST),
    UNKNOWN_STUDIO("STU-005", "No studio behind that door", ErrorType.NOT_FOUND),
    TOO_FAR_FROM_DOOR("STU-006", "Walk to the door first", ErrorType.BAD_REQUEST),
    WRONG_PLACE("STU-007", "Not inside a studio, or already inside it", ErrorType.BAD_REQUEST);

    private final String code;
    private final String message;
    private final ErrorType type;

    StudioEntryError(String code, String message, ErrorType type) {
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
