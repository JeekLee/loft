package com.jeeklee.loft.studio.domain.model;

/**
 * A Loft user as the studio BC sees one (applicant, owner, admin): identity's {@code UserId} string value, a
 * lowercase canonical UUID. The studio never imports identity's types (ADR-0011); adapters convert by value.
 */
public record MemberId(String value) {

    public MemberId {
        value = Uuids.canonical(value, "MemberId");
    }

    @Override
    public String toString() {
        return value;
    }
}
