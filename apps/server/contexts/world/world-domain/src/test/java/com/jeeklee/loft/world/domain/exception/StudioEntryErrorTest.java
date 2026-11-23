package com.jeeklee.loft.world.domain.exception;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.shared.exception.ErrorType;
import org.junit.jupiter.api.Test;

class StudioEntryErrorTest {

    @Test
    void codesMatchThePlanTable() {
        assertThat(StudioEntryError.STUDIO_FULL.getCode()).isEqualTo("STU-001");
        assertThat(StudioEntryError.STUDIO_FULL.getType()).isEqualTo(ErrorType.CONFLICT);
        assertThat(StudioEntryError.PASSWORD_REQUIRED.getCode()).isEqualTo("STU-002");
        assertThat(StudioEntryError.PASSWORD_REQUIRED.getType()).isEqualTo(ErrorType.FORBIDDEN);
        assertThat(StudioEntryError.WRONG_PASSWORD.getCode()).isEqualTo("STU-003");
        assertThat(StudioEntryError.WRONG_PASSWORD.getType()).isEqualTo(ErrorType.FORBIDDEN);
        assertThat(StudioEntryError.TOO_MANY_ATTEMPTS.getCode()).isEqualTo("STU-004");
        assertThat(StudioEntryError.TOO_MANY_ATTEMPTS.getType()).isEqualTo(ErrorType.TOO_MANY_REQUESTS);
        assertThat(StudioEntryError.UNKNOWN_STUDIO.getCode()).isEqualTo("STU-005");
        assertThat(StudioEntryError.UNKNOWN_STUDIO.getType()).isEqualTo(ErrorType.NOT_FOUND);
        assertThat(StudioEntryError.TOO_FAR_FROM_DOOR.getCode()).isEqualTo("STU-006");
        assertThat(StudioEntryError.TOO_FAR_FROM_DOOR.getType()).isEqualTo(ErrorType.BAD_REQUEST);
        assertThat(StudioEntryError.WRONG_PLACE.getCode()).isEqualTo("STU-007");
        assertThat(StudioEntryError.WRONG_PLACE.getType()).isEqualTo(ErrorType.BAD_REQUEST);
    }

    @Test
    void messagesAreFixedTexts() {
        for (StudioEntryError error : StudioEntryError.values()) {
            assertThat(error.getMessage()).isNotBlank().doesNotContain("%");
        }
    }
}
