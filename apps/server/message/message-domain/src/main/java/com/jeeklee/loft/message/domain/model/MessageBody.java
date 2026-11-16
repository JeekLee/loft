package com.jeeklee.loft.message.domain.model;

import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * A message's text (rulings R7, R14): plain text kept as typed, except that C0 control characters other than {@code
 * \n} are removed (so CRLF becomes LF); then 1–500 code points and not blank-only. Never interpreted as HTML or
 * markup anywhere.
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
        raw.codePoints().filter(c -> c == '\n' || c >= 0x20).forEach(clean::appendCodePoint);
        String text = clean.toString();
        int length = text.codePointCount(0, text.length());
        if (length < 1 || length > MAX_CODE_POINTS || text.isBlank()) return Optional.empty();
        return Optional.of(new MessageBody(text));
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
