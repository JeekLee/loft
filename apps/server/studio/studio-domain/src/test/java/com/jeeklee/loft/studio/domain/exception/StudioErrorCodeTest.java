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
            assertThat(code.code()).matches("STU-\\d{3}");
            assertThat(code.message()).isNotBlank();
            assertThat(seen.add(code.code())).as(code.code()).isTrue();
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
            assertThat(announcements[i].code()).isEqualTo("STU-0" + (32 + i));
            assertThat(announcements[i].type())
                    .isEqualTo(
                            i == 4 || i == 5
                                    ? ErrorType.BAD_REQUEST
                                    : i == 6 ? ErrorType.NOT_FOUND : ErrorType.CONFLICT);
        }
        assertThat(StudioErrorCode.PASSWORD_ATTEMPTS_EXCEEDED.code()).isEqualTo("STU-004");
        assertThat(StudioErrorCode.PASSWORD_ATTEMPTS_EXCEEDED.type()).isEqualTo(ErrorType.TOO_MANY_REQUESTS);
        assertThat(StudioErrorCode.ALREADY_HAS_STUDIO_OR_APPLICATION.code()).isEqualTo("STU-008");
        assertThat(StudioErrorCode.ALREADY_HAS_STUDIO_OR_APPLICATION.type()).isEqualTo(ErrorType.CONFLICT);
        assertThat(StudioErrorCode.INVALID_STUDIO_NAME.code()).isEqualTo("STU-009");
        assertThat(StudioErrorCode.INVALID_STUDIO_INTRO.code()).isEqualTo("STU-010");
        assertThat(StudioErrorCode.INVALID_PASSWORD.code()).isEqualTo("STU-011");
        assertThat(StudioErrorCode.NOT_STUDIO_OWNER.code()).isEqualTo("STU-012");
        assertThat(StudioErrorCode.NOT_STUDIO_OWNER.type()).isEqualTo(ErrorType.FORBIDDEN);
        assertThat(StudioErrorCode.INVALID_STATE.code()).isEqualTo("STU-013");
        assertThat(StudioErrorCode.INVALID_STATE.type()).isEqualTo(ErrorType.CONFLICT);
        assertThat(StudioErrorCode.INVALID_REASON.code()).isEqualTo("STU-014");
        assertThat(StudioErrorCode.INVALID_REASON.type()).isEqualTo(ErrorType.BAD_REQUEST);
    }
}
