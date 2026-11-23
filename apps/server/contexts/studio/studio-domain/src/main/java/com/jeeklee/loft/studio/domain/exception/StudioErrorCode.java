package com.jeeklee.loft.studio.domain.exception;

import com.jeeklee.loft.shared.exception.ErrorCode;
import com.jeeklee.loft.shared.exception.ErrorType;

/**
 * Errors of the studio BC ({@code STU-} prefix, plan table in {@code docs/superpowers/plans/2026-11-05-m4-studios.md}).
 * Later units add their codes (STU-001/002/003/005/006/007). Messages are client-safe and never carry a password.
 */
public enum StudioErrorCode implements ErrorCode {
    PASSWORD_ATTEMPTS_EXCEEDED(
            "STU-004", "Too many wrong passwords for this studio; try again later", ErrorType.TOO_MANY_REQUESTS),
    ALREADY_HAS_STUDIO_OR_APPLICATION(
            "STU-008", "You already have a studio or a pending application", ErrorType.CONFLICT),
    INVALID_STUDIO_NAME("STU-009", "Studio name must be 1-20 characters on one line", ErrorType.BAD_REQUEST),
    INVALID_STUDIO_INTRO("STU-010", "Studio introduction must be at most 200 characters", ErrorType.BAD_REQUEST),
    INVALID_PASSWORD("STU-011", "Studio password must be 4-32 characters", ErrorType.BAD_REQUEST),
    NOT_STUDIO_OWNER("STU-012", "You do not own a studio", ErrorType.FORBIDDEN),
    INVALID_STATE("STU-013", "The application or studio is not in a state that allows this", ErrorType.CONFLICT),
    INVALID_REASON("STU-014", "Reason must be 1-200 characters", ErrorType.BAD_REQUEST),
    INVALID_DOOR_INTRO("STU-015", "Door introduction must be at most 80 characters", ErrorType.BAD_REQUEST),
    INVALID_DOOR_PHOTO("STU-016", "Door photo must be an opaque RGB/RGBA PNG of size 96 by 96", ErrorType.BAD_REQUEST),
    DOOR_PHOTO_TOO_LARGE("STU-017", "Door photo must be at most 64 KB", ErrorType.BAD_REQUEST),
    NO_DOOR_PHOTO("STU-018", "No current door photo with this version", ErrorType.NOT_FOUND),
    REGULAR_CAP("STU-020", "A studio can have at most 50 regulars", ErrorType.CONFLICT),
    REGULAR_SELF("STU-021", "The owner cannot add themselves as a regular", ErrorType.BAD_REQUEST),
    REGULAR_NOT_FOUND("STU-022", "No member has that exact nickname or id", ErrorType.NOT_FOUND),
    INVALID_REGULAR("STU-023", "Provide exactly one nickname or userId", ErrorType.BAD_REQUEST),
    ENTRY_BANNED("STU-024", "Studio entry is temporarily banned", ErrorType.FORBIDDEN),
    INVALID_KICK("STU-025", "This studio kick is not allowed", ErrorType.FORBIDDEN),
    INVALID_BAN_MINUTES("STU-026", "Ban minutes must be 0, 10, 30 or 60", ErrorType.BAD_REQUEST),
    KICK_RATE_LIMITED("STU-027", "Too many studio kicks", ErrorType.TOO_MANY_REQUESTS),
    INVALID_DESIGN("STU-029", "Unknown studio design", ErrorType.BAD_REQUEST),
    DESIGN_PUBLIC_ONLY("STU-030", "Admins can change only public studio designs", ErrorType.CONFLICT),
    DESIGN_RATE_LIMITED("STU-031", "Wait ten seconds before changing this studio design", ErrorType.TOO_MANY_REQUESTS),
    ANNOUNCEMENT_PUBLIC_ONLY("STU-032", "Admins can write announcements only for public studios", ErrorType.CONFLICT),
    ANNOUNCEMENT_CAP("STU-033", "At most 10 non-ended announcements are allowed", ErrorType.CONFLICT),
    ANNOUNCEMENT_PIN_CAP("STU-034", "A pinned announcement already exists", ErrorType.CONFLICT),
    ANNOUNCEMENT_OPEN_CAP("STU-035", "An open-ended announcement already exists", ErrorType.CONFLICT),
    INVALID_ANNOUNCEMENT_PERIOD("STU-036", "Invalid announcement period", ErrorType.BAD_REQUEST),
    INVALID_ANNOUNCEMENT_TEXT(
            "STU-037",
            "Announcement title must be 1-40 characters on one line and body at most 300 plain text characters",
            ErrorType.BAD_REQUEST),
    ANNOUNCEMENT_NOT_FOUND("STU-038", "Announcement not found", ErrorType.NOT_FOUND),
    ANNOUNCEMENT_VERSION("STU-039", "Announcement version does not match", ErrorType.CONFLICT),
    APPLICANT_DELETED("STU-040", "The applicant's account no longer exists", ErrorType.CONFLICT);

    private final String code;
    private final String message;
    private final ErrorType type;

    StudioErrorCode(String code, String message, ErrorType type) {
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
