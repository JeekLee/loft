package com.jeeklee.loft.playback.domain.exception;

import com.jeeklee.loft.shared.exception.ErrorCode;
import com.jeeklee.loft.shared.exception.ErrorType;

/** Errors of the playback BC ({@code PLY-} prefix, M5 plan "에러 코드"). Messages are client-safe. */
public enum PlaybackErrorCode implements ErrorCode {
    INVALID_YOUTUBE_URL("PLY-001", "Not a YouTube video link", ErrorType.BAD_REQUEST),
    VIDEO_NOT_PLAYABLE("PLY-002", "This video cannot be played", ErrorType.BAD_REQUEST),
    DURATION_OUT_OF_RANGE("PLY-003", "Songs must be between 1 second and 20 minutes long", ErrorType.BAD_REQUEST),
    QUEUE_FULL("PLY-004", "The queue is full or you already have 5 songs waiting", ErrorType.CONFLICT),
    NOT_INSIDE("PLY-005", "You are not inside this studio", ErrorType.FORBIDDEN),
    NOT_ALLOWED("PLY-006", "You may not change this", ErrorType.FORBIDDEN),
    ITEM_NOT_FOUND("PLY-007", "Queue item not found", ErrorType.NOT_FOUND),
    PERFORM_NEEDS_LRC("PLY-008", "Perform needs an uploaded mp3 with LRC lyrics", ErrorType.BAD_REQUEST),
    INVALID_DELAY("PLY-009", "Delay must be 400-1500 ms in steps of 50", ErrorType.BAD_REQUEST),
    CHANNEL_NOT_FOUND("PLY-010", "Channel not found", ErrorType.NOT_FOUND),
    YOUTUBE_UNAVAILABLE("PLY-011", "YouTube could not be reached", ErrorType.SERVICE_UNAVAILABLE),
    HALL_NEEDS_UPLOAD("PLY-012", "The hall playlist takes admin uploads or YouTube links only", ErrorType.BAD_REQUEST),
    /** An unknown upload or someone else's (ruling R26). */
    UPLOAD_NOT_FOUND("PLY-013", "Upload not found", ErrorType.NOT_FOUND),
    INVALID_SOUNDCLOUD_URL("PLY-014", "이 링크는 추가할 수 없어요", ErrorType.BAD_REQUEST),
    SOUNDCLOUD_UNAVAILABLE("PLY-015", "SoundCloud에 연결할 수 없어요. 잠시 후 다시 시도해 주세요", ErrorType.SERVICE_UNAVAILABLE);

    private final String code;
    private final String message;
    private final ErrorType type;

    PlaybackErrorCode(String code, String message, ErrorType type) {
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
