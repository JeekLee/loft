package com.jeeklee.loft.moderation.domain.exception;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

class ModerationErrorCodeTest {

    @Test
    void codesAreModPrefixedAndUnique() {
        assertThat(Arrays.stream(ModerationErrorCode.values()).map(ModerationErrorCode::getCode))
                .allMatch(code -> code.matches("^MOD-\\d{3}$"))
                .doesNotHaveDuplicates();
        assertThat(Arrays.stream(ModerationErrorCode.values()).map(ModerationErrorCode::getCode))
                .doesNotContain("MOD-001", "MOD-003")
                .contains("MOD-002");
    }
}
