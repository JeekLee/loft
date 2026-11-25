package com.jeeklee.loft.social.application.dto;

import java.util.UUID;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

/** The other person, as the caller sees them now. A deleted account has no name ("탈퇴한 사용자" on the web). */
public record Counterpart(
        @NonNull UUID userId,
        @Nullable String displayName,
        @Nullable String tag,
        boolean friend,
        boolean deleted) {}
