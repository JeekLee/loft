package com.jeeklee.loft.studio.domain.model;

import java.util.Locale;
import java.util.UUID;

/** Canonical lowercase UUID check shared by the studio's UUID-valued ids. */
final class Uuids {

    private Uuids() {}

    static String canonical(String value, String what) {
        String canonical;
        try {
            canonical = UUID.fromString(value).toString();
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(what + " must be a UUID", e);
        }
        // UUID.fromString also accepts short groups, so compare the round trip.
        if (!canonical.equals(value.toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException(what + " must be a UUID in canonical form");
        }
        return canonical;
    }
}
