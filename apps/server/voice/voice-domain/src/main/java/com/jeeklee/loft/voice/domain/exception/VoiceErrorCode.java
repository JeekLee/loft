package com.jeeklee.loft.voice.domain.exception;

import com.jeeklee.loft.shared.exception.ErrorCode;
import com.jeeklee.loft.shared.exception.ErrorType;

/** Voice errors ({@code VOC-}, registered in docs/NAMING.md). */
public enum VoiceErrorCode implements ErrorCode {
    /** {@code loft.features.voice} is off (parallel rule 11, Ruling R17): the endpoint does not exist yet. */
    VOICE_DISABLED("VOC-001", "Voice is not available", ErrorType.NOT_FOUND);

    private final String code;
    private final String message;
    private final ErrorType type;

    VoiceErrorCode(String code, String message, ErrorType type) {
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
