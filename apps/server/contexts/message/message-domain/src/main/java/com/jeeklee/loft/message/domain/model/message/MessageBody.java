package com.jeeklee.loft.message.domain.model.message;

import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * A message's text (rulings R7, R14): plain text kept as typed, except that C0 control characters other than {@code
 * \n} are removed (so CRLF becomes LF), and so are the bidi embedding, override and isolate controls U+202A–U+202E and
 * U+2066–U+2069 (they could visually reorder a preview or the admin evidence line); then 1–500 code points and not
 * blank-only. Never interpreted as HTML or
 * markup anywhere. "Blank-only" includes invisible fillers ({@link #looksBlank}).
 */
public record MessageBody(String value) {
    public static final int MAX_CODE_POINTS = 500;
    public static final int PREVIEW_CODE_POINTS = 80;

    public MessageBody {
        Objects.requireNonNull(value);
    }

    /** Client input: empty when the cleaned text is blank or longer than 500 code points (MSG-001). */
    public static Optional<MessageBody> parse(@Nullable String raw) {
        if (raw == null) return Optional.empty();
        StringBuilder clean = new StringBuilder(raw.length());
        raw.codePoints()
                .filter(c -> c == '\n' || (c >= 0x20 && !isBidiControl(c)))
                .forEach(clean::appendCodePoint);
        String text = clean.toString();
        int length = text.codePointCount(0, text.length());
        if (length < 1 || length > MAX_CODE_POINTS || looksBlank(text)) return Optional.empty();
        return Optional.of(new MessageBody(text));
    }

    /** U+202A–U+202E (LRE, RLE, PDF, LRO, RLO) and U+2066–U+2069 (LRI, RLI, FSI, PDI). */
    static boolean isBidiControl(int c) {
        return (c >= 0x202A && c <= 0x202E) || (c >= 0x2066 && c <= 0x2069);
    }

    /**
     * Blank-only for ruling R7: whitespace, Unicode space separators ({@code \\p{Z}}, e.g. NBSP, U+3000) and the
     * invisible fillers people use as "empty" text — zero-width U+200B–U+200D, U+2060, U+FEFF and the Hangul fillers
     * U+115F, U+1160, U+3164. Only the check ignores them; the body is stored as typed.
     */
    static boolean looksBlank(String text) {
        return text.codePoints()
                .allMatch(c -> Character.isWhitespace(c)
                        || Character.isSpaceChar(c)
                        || (c >= 0x200B && c <= 0x200D)
                        || c == 0x2060
                        || c == 0xFEFF
                        || c == 0x115F
                        || c == 0x1160
                        || c == 0x3164);
    }

    /** A body read back from storage (validated when it was written). */
    public static MessageBody stored(String value) {
        return new MessageBody(value);
    }

    /** One line of at most 80 code points; longer text ends with an ellipsis inside the 80. */
    public String preview() {
        String line = value.replace('\n', ' ');
        int length = line.codePointCount(0, line.length());
        if (length <= PREVIEW_CODE_POINTS) return line;
        int end = line.offsetByCodePoints(0, PREVIEW_CODE_POINTS - 1);
        return line.substring(0, end) + "…";
    }
}
