package com.jeeklee.loft.playback.domain;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.shared.exception.AbstractException;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;

/** Asserts that code throws a given {@code PLY-} error. */
public final class PlaybackAssertions {

    private PlaybackAssertions() {}

    public static void assertFails(PlaybackErrorCode code, ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOf(AbstractException.class)
                .extracting(e -> ((AbstractException) e).errorCode())
                .isEqualTo(code);
    }
}
