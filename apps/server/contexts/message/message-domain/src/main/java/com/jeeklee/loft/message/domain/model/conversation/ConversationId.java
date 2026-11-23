package com.jeeklee.loft.message.domain.model.conversation;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A canonical (lower-case) UUIDv7 string: string order is time order. */
public record ConversationId(String value) {
    public ConversationId {
        Objects.requireNonNull(value);
        if (!UUID.fromString(value).toString().equals(value))
            throw new IllegalArgumentException("canonical UUID required");
    }

    /** Empty for anything but a canonical UUID (client input). */
    public static Optional<ConversationId> parse(@Nullable String value) {
        if (value == null) return Optional.empty();
        try {
            return Optional.of(new ConversationId(value));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    public boolean isAfter(ConversationId other) {
        return value.compareTo(other.value) > 0;
    }

    @Override
    public String toString() {
        return value;
    }
}
