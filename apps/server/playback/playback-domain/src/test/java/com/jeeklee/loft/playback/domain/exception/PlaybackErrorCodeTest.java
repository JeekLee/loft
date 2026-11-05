package com.jeeklee.loft.playback.domain.exception;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.shared.exception.ErrorType;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class PlaybackErrorCodeTest {

    @Test
    void codesArePlyPrefixedUniqueAndNumberedOneToFifteen() {
        assertThat(Arrays.stream(PlaybackErrorCode.values()).map(PlaybackErrorCode::code))
                .allMatch(code -> code.matches("^PLY-\\d{3}$"))
                .doesNotHaveDuplicates()
                .containsExactly(
                        "PLY-001", "PLY-002", "PLY-003", "PLY-004", "PLY-005", "PLY-006", "PLY-007", "PLY-008",
                        "PLY-009", "PLY-010", "PLY-011", "PLY-012", "PLY-013", "PLY-014", "PLY-015");
    }

    @Test
    void statusesFollowThePlanTable() {
        assertThat(PlaybackErrorCode.QUEUE_FULL.type()).isEqualTo(ErrorType.CONFLICT);
        assertThat(PlaybackErrorCode.NOT_INSIDE.type()).isEqualTo(ErrorType.FORBIDDEN);
        assertThat(PlaybackErrorCode.NOT_ALLOWED.type()).isEqualTo(ErrorType.FORBIDDEN);
        assertThat(PlaybackErrorCode.ITEM_NOT_FOUND.type()).isEqualTo(ErrorType.NOT_FOUND);
        assertThat(PlaybackErrorCode.CHANNEL_NOT_FOUND.type()).isEqualTo(ErrorType.NOT_FOUND);
        assertThat(PlaybackErrorCode.UPLOAD_NOT_FOUND.type()).isEqualTo(ErrorType.NOT_FOUND);
        assertThat(PlaybackErrorCode.YOUTUBE_UNAVAILABLE.type().status()).isEqualTo(503);
    }
}
