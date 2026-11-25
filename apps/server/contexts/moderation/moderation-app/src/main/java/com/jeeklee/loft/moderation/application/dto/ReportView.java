package com.jeeklee.loft.moderation.application.dto;

import java.time.Instant;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

/**
 * A report as the admin list shows it. Names are the accounts' current nicknames ({@code name#tag}); null when the
 * account was deleted (or never picked one). The context keeps the target's nickname as it was when reported.
 */
public record ReportView(
        @NonNull String id,
        @NonNull String reporterId,
        @Nullable String reporterName,
        @NonNull String targetId,
        @Nullable String targetName,
        @NonNull String reason,
        @Nullable String detail,
        @NonNull ReportContextView context,
        @NonNull Instant createdAt,
        @NonNull ReportSubjectView subject) {}
