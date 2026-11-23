package com.jeeklee.loft.identity.domain.model.user;

import java.util.Locale;
import java.util.regex.Pattern;

/** The 4-digit discriminator after {@code #} ({@code 0000}-{@code 9999}), assigned by the server. */
public record NicknameTag(int number) {

    /** Number of distinct tags. */
    public static final int COUNT = 10_000;

    private static final Pattern FOUR_DIGITS = Pattern.compile("\\d{4}");

    public NicknameTag {
        if (number < 0 || number >= COUNT) {
            throw new IllegalArgumentException("Nickname tag out of range: " + number);
        }
    }

    public static NicknameTag of(int number) {
        return new NicknameTag(number);
    }

    /** Parses the 4-digit form, e.g. {@code "0042"}. */
    public static NicknameTag parse(String value) {
        if (!FOUR_DIGITS.matcher(value).matches()) {
            throw new IllegalArgumentException("Nickname tag must be 4 digits");
        }
        return new NicknameTag(Integer.parseInt(value));
    }

    /** Zero-padded 4-digit form. */
    public String value() {
        return String.format(Locale.ROOT, "%04d", number);
    }

    @Override
    public String toString() {
        return value();
    }
}
