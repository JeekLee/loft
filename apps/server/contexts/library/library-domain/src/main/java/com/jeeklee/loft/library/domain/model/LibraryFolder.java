package com.jeeklee.loft.library.domain.model;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

@CheckReturnValue
public record LibraryFolder(UUID id, @Nullable UUID parentId, String name, Instant createdAt) {}
