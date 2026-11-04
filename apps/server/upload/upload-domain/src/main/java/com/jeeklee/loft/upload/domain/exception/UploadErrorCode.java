package com.jeeklee.loft.upload.domain.exception;

import com.jeeklee.loft.shared.exception.ErrorCode;
import com.jeeklee.loft.shared.exception.ErrorType;

/** Errors of the upload BC ({@code UPL-} prefix, M5 plan error table). Messages are client-safe. */
public enum UploadErrorCode implements ErrorCode {
    NOT_MP3("UPL-001", "The file is not an mp3", ErrorType.BAD_REQUEST),
    FILE_TOO_LARGE("UPL-002", "The mp3 must be at most 20 MB", ErrorType.PAYLOAD_TOO_LARGE),
    QUOTA_EXCEEDED("UPL-003", "Upload storage is full (200 MB per person)", ErrorType.CONFLICT),
    UPLOAD_NOT_FOUND("UPL-004", "Upload not found", ErrorType.NOT_FOUND),
    INVALID_LYRICS(
            "UPL-005",
            "Lyrics must be at most 10,000 characters, and LRC lyrics need at least one time tag",
            ErrorType.BAD_REQUEST),
    INVALID_TITLE("UPL-006", "Title must be 1-100 characters", ErrorType.BAD_REQUEST),
    INVALID_COVER("UPL-007", "The cover must be a jpg, png or webp image of at most 2 MB", ErrorType.BAD_REQUEST),
    STORAGE_UNAVAILABLE("UPL-008", "Storage is unavailable, try again", ErrorType.SERVICE_UNAVAILABLE);

    private final String code;
    private final String message;
    private final ErrorType type;

    UploadErrorCode(String code, String message, ErrorType type) {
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
