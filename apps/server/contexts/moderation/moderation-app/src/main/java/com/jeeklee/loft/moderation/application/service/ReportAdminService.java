package com.jeeklee.loft.moderation.application.service;

import com.jeeklee.loft.moderation.application.dto.ReportPage;
import com.jeeklee.loft.moderation.domain.model.common.MemberId;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/** Converts adapter inputs before crossing the proxied transaction boundary (ADR-0038). */
@Service
@RequiredArgsConstructor
public class ReportAdminService {
    private final ReportAdminTransactions reportAdminTransactions;

    public static final int DEFAULT_LIMIT = 20;

    public static final int MAX_LIMIT = 100;

    public ReportPage pageForCaller(String viewer, @Nullable String cursor, @Nullable Integer limit) {
        return page(MemberIds.viewer(viewer), cursor, limit);
    }

    public ReportPage page(MemberId viewer, @Nullable String cursor, @Nullable Integer limit) {
        return reportAdminTransactions.page(viewer, cursor, limit);
    }
}
