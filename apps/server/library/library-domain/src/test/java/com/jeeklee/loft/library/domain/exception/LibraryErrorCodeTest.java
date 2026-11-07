package com.jeeklee.loft.library.domain.exception;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.*;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class LibraryErrorCodeTest {
    @Test
    void codesAndStatusesMatchTheContract() {
        var codes = Arrays.stream(LibraryErrorCode.values())
                .collect(Collectors.toMap(LibraryErrorCode::code, c -> c.type().status()));
        assertThat(codes)
                .containsExactlyInAnyOrderEntriesOf(Map.of(
                        "LIB-001", 404, "LIB-002", 400, "LIB-003", 409, "LIB-004", 409, "LIB-005", 409, "LIB-006", 409,
                        "LIB-007", 409, "LIB-008", 409, "LIB-009", 409, "LIB-010", 400));
    }
}
