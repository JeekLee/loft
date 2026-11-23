package com.jeeklee.loft.library.domain.exception;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class TrackErrorCodeTest {

    @Test
    void codesAndStatusesMatchThePlan() {
        Map<String, Integer> byCode = Arrays.stream(TrackErrorCode.values())
                .collect(Collectors.toMap(
                        TrackErrorCode::getCode, c -> c.getType().status()));

        assertThat(byCode)
                .containsExactlyInAnyOrderEntriesOf(Map.of(
                        "UPL-001", 400,
                        "UPL-002", 413,
                        "UPL-003", 409,
                        "UPL-004", 404,
                        "UPL-006", 400,
                        "UPL-007", 400,
                        "UPL-008", 503));
    }
}
