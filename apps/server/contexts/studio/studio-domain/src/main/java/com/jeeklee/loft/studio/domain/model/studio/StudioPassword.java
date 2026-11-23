package com.jeeklee.loft.studio.domain.model.studio;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;

/**
 * A studio lock password in plain text, 4-32 code points, kept as typed (not trimmed or normalized). Lives only
 * between the request and the hasher: never stored, logged or echoed. {@link #toString()} is masked and errors
 * never include the value; {@link #reveal()} is for the hasher alone.
 */
public final class StudioPassword {

    public static final int MIN_LENGTH = 4;
    public static final int MAX_LENGTH = 32;

    private final String value;

    private StudioPassword(String value) {
        this.value = value;
    }

    /**
     * Validates {@code raw}.
     *
     * @throws com.jeeklee.loft.shared.exception.BadRequestException {@code STU-011}
     */
    public static StudioPassword of(String raw) {
        int length = raw.codePointCount(0, raw.length());
        if (length < MIN_LENGTH || length > MAX_LENGTH) {
            throw ExceptionCreator.create(StudioErrorCode.INVALID_PASSWORD);
        }
        return new StudioPassword(raw);
    }

    /** The plain text, for hashing or comparing with a hash only. */
    public String reveal() {
        return value;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof StudioPassword other && value.equals(other.value);
    }

    @Override
    public int hashCode() {
        return value.hashCode();
    }

    @Override
    public String toString() {
        return "StudioPassword[****]";
    }
}
