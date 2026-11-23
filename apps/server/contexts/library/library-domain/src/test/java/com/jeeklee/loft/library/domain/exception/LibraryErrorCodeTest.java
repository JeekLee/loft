package com.jeeklee.loft.library.domain.exception;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.*;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class LibraryErrorCodeTest {
    @Test
    void codesAndStatusesMatchTheContract() {
        var codes = Arrays.stream(LibraryErrorCode.values())
                .collect(Collectors.toMap(
                        LibraryErrorCode::getCode, c -> c.getType().status()));
        assertThat(codes)
                .containsExactlyInAnyOrderEntriesOf(Map.ofEntries(
                        Map.entry("LIB-001", 404),
                        Map.entry("LIB-002", 400),
                        Map.entry("LIB-003", 409),
                        Map.entry("LIB-004", 409),
                        Map.entry("LIB-005", 409),
                        Map.entry("LIB-006", 409),
                        Map.entry("LIB-007", 409),
                        Map.entry("LIB-008", 409),
                        Map.entry("LIB-009", 409),
                        Map.entry("LIB-010", 400),
                        Map.entry("LIB-011", 400)));
    }
}
