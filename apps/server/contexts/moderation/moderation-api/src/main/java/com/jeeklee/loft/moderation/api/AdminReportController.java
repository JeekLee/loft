package com.jeeklee.loft.moderation.api;

import com.jeeklee.loft.moderation.api.response.ReportPageResponse;
import com.jeeklee.loft.moderation.application.service.ReportAdminService;
import java.security.Principal;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.RestController;

/** {@code GET /api/admin/reports}. The admin check is the use case's (current role, KI-005). */
@RestController
@ConditionalOnProperty(name = ModerationFeature.PROPERTY, havingValue = "true")
public class AdminReportController implements AdminReportApi {

    private final ReportAdminService reports;

    public AdminReportController(ReportAdminService reports) {
        this.reports = reports;
    }

    @Override
    public ReportPageResponse listReports(Principal principal, @Nullable String cursor, @Nullable Integer limit) {
        return ReportPageResponse.of(reports.page(MemberIds.viewer(principal), cursor, limit));
    }
}
