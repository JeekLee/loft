package com.jeeklee.loft.playback.domain.model.channel;

import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;

/** How long an item plays: 1 second to 20 minutes ({@code PLY-003}). */
public record SongDuration(int ms) {

    public static final int MIN_MS = 1_000;
    public static final int MAX_MS = 20 * 60 * 1_000;

    public SongDuration {
        if (ms < MIN_MS || ms > MAX_MS) {
            throw ExceptionCreator.create(PlaybackErrorCode.DURATION_OUT_OF_RANGE);
        }
    }

    /** {@code ms} as a duration, {@code PLY-003} when it is outside the range (including beyond an int). */
    public static SongDuration ofMillis(long ms) {
        if (ms < MIN_MS || ms > MAX_MS) {
            throw ExceptionCreator.create(PlaybackErrorCode.DURATION_OUT_OF_RANGE);
        }
        return new SongDuration((int) ms);
    }
}
