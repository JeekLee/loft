package com.jeeklee.loft.moderation.api.response;

import com.jeeklee.loft.moderation.application.service.ReportPage;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** {@code GET /api/admin/reports} answer (planner contract): newest first. */
@Schema(name = "AdminReportPage")
public record ReportPageResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<ReportResponse> items,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                types = {"string", "null"},
                description = "Pass as ?cursor= for the next page; null on the last page")
        @Nullable
        String nextCursor) {

    public static ReportPageResponse of(ReportPage page) {
        return new ReportPageResponse(
                page.items().stream().map(ReportResponse::of).toList(), page.nextCursor());
    }
}
