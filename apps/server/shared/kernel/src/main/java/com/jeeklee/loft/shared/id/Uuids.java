package com.jeeklee.loft.shared.id;

import java.util.Locale;
import java.util.UUID;

/** UUID-valued ids: one check for the lowercase canonical spelling every BC stores. */
public final class Uuids {

    private Uuids() {}

    /**
     * The lowercase canonical form of {@code value}. Upper-case input is accepted and lowered; anything else that
     * is not a UUID in canonical form is rejected with a message naming {@code what}.
     */
    public static String canonical(String value, String what) {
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
