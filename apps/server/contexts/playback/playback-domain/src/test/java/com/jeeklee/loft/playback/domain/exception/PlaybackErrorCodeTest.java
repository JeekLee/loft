package com.jeeklee.loft.playback.domain.exception;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.shared.exception.ErrorType;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class PlaybackErrorCodeTest {

    @Test
    void codesAreUniqueAndNeverReuseRetiredNumbers() {
        assertThat(Arrays.stream(PlaybackErrorCode.values()).map(PlaybackErrorCode::getCode))
                .allMatch(code -> code.matches("^PLY-\\d{3}$"))
                .doesNotHaveDuplicates()
                .containsExactly(
                        "PLY-003", "PLY-004", "PLY-005", "PLY-006", "PLY-007", "PLY-008", "PLY-009", "PLY-010",
                        "PLY-013", "PLY-014", "PLY-015", "PLY-016", "PLY-017");
    }

    @Test
    void statusesFollowThePlanTable() {
        assertThat(PlaybackErrorCode.QUEUE_FULL.getType()).isEqualTo(ErrorType.CONFLICT);
        assertThat(PlaybackErrorCode.NOT_INSIDE.getType()).isEqualTo(ErrorType.FORBIDDEN);
        assertThat(PlaybackErrorCode.NOT_ALLOWED.getType()).isEqualTo(ErrorType.FORBIDDEN);
        assertThat(PlaybackErrorCode.ITEM_NOT_FOUND.getType()).isEqualTo(ErrorType.NOT_FOUND);
        assertThat(PlaybackErrorCode.CHANNEL_NOT_FOUND.getType()).isEqualTo(ErrorType.NOT_FOUND);
        assertThat(PlaybackErrorCode.UPLOAD_NOT_FOUND.getType()).isEqualTo(ErrorType.NOT_FOUND);
        assertThat(PlaybackErrorCode.SOUNDCLOUD_UNAVAILABLE.getType().status()).isEqualTo(503);
    }
}
