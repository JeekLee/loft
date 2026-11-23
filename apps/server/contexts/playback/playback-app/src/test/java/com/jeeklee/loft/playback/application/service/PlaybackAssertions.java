package com.jeeklee.loft.playback.application.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.shared.exception.AbstractException;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;

final class PlaybackAssertions {

    private PlaybackAssertions() {}

    static void assertFails(PlaybackErrorCode code, ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOf(AbstractException.class)
                .extracting(e -> ((AbstractException) e).errorCode())
                .isEqualTo(code);
    }
}
