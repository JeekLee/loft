package com.jeeklee.loft.moderation.api.controller;

import com.jeeklee.loft.moderation.api.api.AdminReportApi;
import com.jeeklee.loft.moderation.api.response.ReportPageResponse;
import com.jeeklee.loft.moderation.application.service.ReportAdminService;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import com.jeeklee.loft.shared.support.security.annotation.RequireAuthority;
import com.jeeklee.loft.shared.support.security.enums.Authority;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.RestController;

/** {@code GET /api/admin/reports}. The admin check is the use case's (current role, KI-005). */
@RequireAuthority(Authority.ADMIN)
@RestController
@RequiredArgsConstructor
public class AdminReportController implements AdminReportApi {

    private final ReportAdminService reportAdminService;

    @Override
    public ReportPageResponse listReports(
            @CurrentUserId String callerId, @Nullable String cursor, @Nullable Integer limit) {
        return ReportPageResponse.of(reportAdminService.page(MemberIds.viewer(callerId), cursor, limit));
    }
}
