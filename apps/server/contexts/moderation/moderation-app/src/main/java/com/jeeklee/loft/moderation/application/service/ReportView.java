package com.jeeklee.loft.moderation.application.service;

import com.jeeklee.loft.moderation.domain.model.common.MemberId;
import com.jeeklee.loft.moderation.domain.model.report.ReportContext;
import com.jeeklee.loft.moderation.domain.model.report.ReportId;
import com.jeeklee.loft.moderation.domain.model.report.ReportReason;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * A report as the admin list shows it. Names are the accounts' current nicknames ({@code name#tag}); null when the
 * account was deleted (or never picked one). The context keeps the target's nickname as it was when reported.
 */
public record ReportView(
        ReportId id,
        MemberId reporterId,
        @Nullable String reporterName,
        MemberId targetId,
        @Nullable String targetName,
        ReportReason reason,
        @Nullable String detail,
        ReportContext context,
        Instant createdAt,
        ReportSubjectView subject) {}
