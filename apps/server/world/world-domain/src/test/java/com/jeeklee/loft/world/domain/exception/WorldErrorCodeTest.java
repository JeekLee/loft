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
            assertThat(code.code()).matches("WLD-\\d{3}");
            assertThat(code.message()).isNotBlank();
            assertThat(seen.add(code.code())).as(code.code()).isTrue();
        }
    }

    @Test
    void worldFullIsTheFirstCode() {
        assertThat(WorldErrorCode.WORLD_FULL.code()).isEqualTo("WLD-001");
    }
}
