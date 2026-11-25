package com.jeeklee.archfixture.studio.domain;

import java.util.Optional;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

public final class NullabilityFixtures {
    private NullabilityFixtures() {}

    public record Missing(String value) {}

    public record Declared(@NonNull String value, @Nullable String absent, int primitive, byte @Nullable [] bytes) {
        public Declared {
            if (primitive < 0) throw new IllegalArgumentException("negative primitive");
        }
    }

    public record Wrapped(@NonNull Optional<String> value) {}

    public static final class OptionalField {
        final Optional<String> value = Optional.empty();
    }
}
