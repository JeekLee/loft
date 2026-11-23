package com.jeeklee.loft.playback.domain.model.channel;

import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;

/**
 * The audience's fixed delay {@code D} (ruling R6): every listener plays at {@code serverNow − startedAt − D}, so
 * a performer (M6) is heard in sync. 400–1500 ms in steps of 50 ({@code PLY-009}), default 500. A channel's new
 * value applies from its next item: a playing item keeps the delay it started with.
 */
public record ListenerDelay(int ms) {

    public static final int MIN_MS = 400;
    public static final int MAX_MS = 1500;
    public static final int STEP_MS = 50;
    public static final ListenerDelay DEFAULT = new ListenerDelay(500);

    public ListenerDelay {
        if (ms < MIN_MS || ms > MAX_MS || ms % STEP_MS != 0) {
            throw ExceptionCreator.create(PlaybackErrorCode.INVALID_DELAY);
        }
    }
}
