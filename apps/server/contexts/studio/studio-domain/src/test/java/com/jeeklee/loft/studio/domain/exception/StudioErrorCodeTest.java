package com.jeeklee.loft.studio.domain.exception;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.shared.exception.ErrorType;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class StudioErrorCodeTest {

    @Test
    void codesFollowTheStuFormatAndAreUnique() {
        Set<String> seen = new HashSet<>();
        for (StudioErrorCode code : StudioErrorCode.values()) {
            assertThat(code.getCode()).matches("STU-\\d{3}");
            assertThat(code.getMessage()).isNotBlank();
            assertThat(seen.add(code.getCode())).as(code.getCode()).isTrue();
        }
    }

    @Test
    void codesAndStatusesMatchThePlanTable() {
        StudioErrorCode[] announcements = {
            StudioErrorCode.ANNOUNCEMENT_PUBLIC_ONLY,
            StudioErrorCode.ANNOUNCEMENT_CAP,
            StudioErrorCode.ANNOUNCEMENT_PIN_CAP,
            StudioErrorCode.ANNOUNCEMENT_OPEN_CAP,
            StudioErrorCode.INVALID_ANNOUNCEMENT_PERIOD,
            StudioErrorCode.INVALID_ANNOUNCEMENT_TEXT,
            StudioErrorCode.ANNOUNCEMENT_NOT_FOUND,
            StudioErrorCode.ANNOUNCEMENT_VERSION
        };
        for (int i = 0; i < announcements.length; i++) {
            assertThat(announcements[i].getCode()).isEqualTo("STU-0" + (32 + i));
            assertThat(announcements[i].getType())
                    .isEqualTo(
                            i == 4 || i == 5
                                    ? ErrorType.BAD_REQUEST
                                    : i == 6 ? ErrorType.NOT_FOUND : ErrorType.CONFLICT);
        }
        assertThat(StudioErrorCode.PASSWORD_ATTEMPTS_EXCEEDED.getCode()).isEqualTo("STU-004");
        assertThat(StudioErrorCode.PASSWORD_ATTEMPTS_EXCEEDED.getType()).isEqualTo(ErrorType.TOO_MANY_REQUESTS);
        assertThat(StudioErrorCode.ALREADY_HAS_STUDIO_OR_APPLICATION.getCode()).isEqualTo("STU-008");
        assertThat(StudioErrorCode.ALREADY_HAS_STUDIO_OR_APPLICATION.getType()).isEqualTo(ErrorType.CONFLICT);
        assertThat(StudioErrorCode.INVALID_STUDIO_NAME.getCode()).isEqualTo("STU-009");
        assertThat(StudioErrorCode.INVALID_STUDIO_INTRO.getCode()).isEqualTo("STU-010");
        assertThat(StudioErrorCode.INVALID_PASSWORD.getCode()).isEqualTo("STU-011");
        assertThat(StudioErrorCode.NOT_STUDIO_OWNER.getCode()).isEqualTo("STU-012");
        assertThat(StudioErrorCode.NOT_STUDIO_OWNER.getType()).isEqualTo(ErrorType.FORBIDDEN);
        assertThat(StudioErrorCode.INVALID_STATE.getCode()).isEqualTo("STU-013");
        assertThat(StudioErrorCode.INVALID_STATE.getType()).isEqualTo(ErrorType.CONFLICT);
        assertThat(StudioErrorCode.INVALID_REASON.getCode()).isEqualTo("STU-014");
        assertThat(StudioErrorCode.INVALID_REASON.getType()).isEqualTo(ErrorType.BAD_REQUEST);
    }
}
