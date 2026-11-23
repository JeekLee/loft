package com.jeeklee.loft.identity.domain.model.user;

import com.jeeklee.loft.identity.domain.exception.IdentityErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.text.Normalizer;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The name part of a nickname. Normalized (NFC, trimmed, inner space runs collapsed to one) and validated: 2-12
 * characters of Hangul syllables, ASCII letters, digits, {@code _} and inner spaces; reserved words rejected.
 * Names may repeat across users; {@link #key()} plus the tag is what must be unique.
 */
public final class NicknameName {

    public static final int MIN_LENGTH = 2;
    public static final int MAX_LENGTH = 12;

    private static final Pattern ALLOWED = Pattern.compile("[\\uAC00-\\uD7A3A-Za-z0-9_ ]+");
    private static final Pattern SPACE_RUN = Pattern.compile(" {2,}");
    private static final Set<String> RESERVED = Set.of(
            // "administrator" is longer than MAX_LENGTH; kept so the list survives a length change.
            "admin", "administrator", "loft", "system", "관리자", "운영자", "시스템");

    private final String value;
    private final String key;

    private NicknameName(String value) {
        this.value = value;
        this.key = value.toLowerCase(Locale.ROOT);
    }

    /**
     * Normalizes and validates {@code raw}.
     *
     * @throws com.jeeklee.loft.shared.exception.BadRequestException {@code IDN-001} for a bad format,
     *     {@code IDN-002} for a reserved word
     */
    public static NicknameName of(String raw) {
        String value = SPACE_RUN
                .matcher(Normalizer.normalize(raw, Normalizer.Form.NFC).strip())
                .replaceAll(" ");
        int length = value.codePointCount(0, value.length());
        if (length < MIN_LENGTH
                || length > MAX_LENGTH
                || !ALLOWED.matcher(value).matches()) {
            throw ExceptionCreator.create(IdentityErrorCode.INVALID_NICKNAME);
        }
        if (RESERVED.contains(value.replace(" ", "").toLowerCase(Locale.ROOT))) {
            throw ExceptionCreator.create(IdentityErrorCode.RESERVED_NICKNAME);
        }
        return new NicknameName(value);
    }

    /** The normalized name as the user sees it. */
    public String value() {
        return value;
    }

    /** Comparison key (lowercase); (key, tag) is unique across users. */
    public String key() {
        return key;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof NicknameName other && value.equals(other.value);
    }

    @Override
    public int hashCode() {
        return value.hashCode();
    }

    @Override
    public String toString() {
        return value;
    }
}
