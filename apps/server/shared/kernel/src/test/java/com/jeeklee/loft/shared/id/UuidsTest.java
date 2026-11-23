package com.jeeklee.loft.shared.id;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class UuidsTest {

    private static final String ID = "0192f1a4-7b3c-7d2e-8f10-123456789abc";

    @Test
    void keepsALowercaseCanonicalUuid() {
        assertThat(Uuids.canonical(ID, "MemberId")).isEqualTo(ID);
    }

    @Test
    void lowersAnUppercaseUuid() {
        assertThat(Uuids.canonical(ID.toUpperCase(), "MemberId")).isEqualTo(ID);
    }

    @Test
    void rejectsShortGroupsThatUuidFromStringWouldAccept() {
        assertThatThrownBy(() -> Uuids.canonical("1-2-3-4-5", "MemberId"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("MemberId must be a UUID in canonical form");
    }

    @Test
    void rejectsANonUuidNamingTheId() {
        assertThatThrownBy(() -> Uuids.canonical("not-a-uuid", "ReportId"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("ReportId must be a UUID");
    }
}
