package com.jeeklee.loft.moderation.application.dto;

import com.jeeklee.loft.moderation.domain.model.common.MemberId;
import com.jeeklee.loft.moderation.domain.model.report.ReportContext;
import com.jeeklee.loft.moderation.domain.model.report.ReportId;
import com.jeeklee.loft.moderation.domain.model.report.ReportReason;
import java.time.Instant;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

/**
 * A report as the admin list shows it. Names are the accounts' current nicknames ({@code name#tag}); null when the
 * account was deleted (or never picked one). The context keeps the target's nickname as it was when reported.
 */
public record ReportView(
        @NonNull ReportId id,
        @NonNull MemberId reporterId,
        @Nullable String reporterName,
        @NonNull MemberId targetId,
        @Nullable String targetName,
        @NonNull ReportReason reason,
        @Nullable String detail,
        @NonNull ReportContext context,
        @NonNull Instant createdAt,
        @NonNull ReportSubjectView subject) {}
