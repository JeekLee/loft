package com.jeeklee.loft.world.domain.exception;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class WorldErrorCodeTest {

    @Test
    void codesFollowTheWldFormatAndAreUnique() {
        Set<String> seen = new HashSet<>();
        for (WorldErrorCode code : WorldErrorCode.values()) {
            assertThat(code.getCode()).matches("WLD-\\d{3}");
            assertThat(code.getMessage()).isNotBlank();
            assertThat(seen.add(code.getCode())).as(code.getCode()).isTrue();
        }
    }

    @Test
    void worldFullIsTheFirstCode() {
        assertThat(WorldErrorCode.WORLD_FULL.getCode()).isEqualTo("WLD-001");
    }
}
