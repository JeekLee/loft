package com.jeeklee.loft.world.domain.exception;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.shared.exception.ErrorType;
import org.junit.jupiter.api.Test;

class StudioEntryErrorTest {

    @Test
    void codesMatchThePlanTable() {
        assertThat(StudioEntryError.STUDIO_FULL.code()).isEqualTo("STU-001");
        assertThat(StudioEntryError.STUDIO_FULL.type()).isEqualTo(ErrorType.CONFLICT);
        assertThat(StudioEntryError.PASSWORD_REQUIRED.code()).isEqualTo("STU-002");
        assertThat(StudioEntryError.PASSWORD_REQUIRED.type()).isEqualTo(ErrorType.FORBIDDEN);
        assertThat(StudioEntryError.WRONG_PASSWORD.code()).isEqualTo("STU-003");
        assertThat(StudioEntryError.WRONG_PASSWORD.type()).isEqualTo(ErrorType.FORBIDDEN);
        assertThat(StudioEntryError.TOO_MANY_ATTEMPTS.code()).isEqualTo("STU-004");
        assertThat(StudioEntryError.TOO_MANY_ATTEMPTS.type()).isEqualTo(ErrorType.TOO_MANY_REQUESTS);
        assertThat(StudioEntryError.UNKNOWN_STUDIO.code()).isEqualTo("STU-005");
        assertThat(StudioEntryError.UNKNOWN_STUDIO.type()).isEqualTo(ErrorType.NOT_FOUND);
        assertThat(StudioEntryError.TOO_FAR_FROM_DOOR.code()).isEqualTo("STU-006");
        assertThat(StudioEntryError.TOO_FAR_FROM_DOOR.type()).isEqualTo(ErrorType.BAD_REQUEST);
        assertThat(StudioEntryError.WRONG_PLACE.code()).isEqualTo("STU-007");
        assertThat(StudioEntryError.WRONG_PLACE.type()).isEqualTo(ErrorType.BAD_REQUEST);
    }

    @Test
    void messagesAreFixedTexts() {
        for (StudioEntryError error : StudioEntryError.values()) {
            assertThat(error.message()).isNotBlank().doesNotContain("%");
        }
    }
}
