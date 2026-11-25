package com.jeeklee.loft.world.domain.model.presence;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import java.util.Optional;
import lombok.NonNull;

/** A speech bubble's text: trimmed (Unicode whitespace), 1..{@value #MAX_CODE_POINTS} code points. */
@CheckReturnValue
public record ChatText(@NonNull String value) {

    public static final int MAX_CODE_POINTS = 80;

    public ChatText {
        int length = value.codePointCount(0, value.length());
        if (length < 1 || length > MAX_CODE_POINTS || !value.strip().equals(value)) {
            throw new IllegalArgumentException("Chat text must be trimmed and 1-80 code points");
        }
    }

    /** Trims {@code raw}; empty when nothing or more than 80 code points remain. */
    public static Optional<ChatText> parse(String raw) {
        String trimmed = raw.strip();
        int length = trimmed.codePointCount(0, trimmed.length());
        if (length < 1 || length > MAX_CODE_POINTS) {
            return Optional.empty();
        }
        return Optional.of(new ChatText(trimmed));
    }
}
