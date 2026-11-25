package com.jeeklee.archfixture.studio.application.dto;

import java.util.Optional;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

public final class NullabilityDtos {
    private NullabilityDtos() {}

    public record Missing(String value) {}

    public record Declared(@NonNull String value, @Nullable String absent) {}

    public record Wrapped(@NonNull Optional<String> value) {}
}
