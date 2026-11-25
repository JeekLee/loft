package com.jeeklee.loft.track.domain.model.library;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import java.time.Instant;
import java.util.UUID;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

@CheckReturnValue
public record LibraryFolder(
        @NonNull UUID id,
        @Nullable UUID parentId,
        @NonNull String name,
        @NonNull Instant createdAt) {}
