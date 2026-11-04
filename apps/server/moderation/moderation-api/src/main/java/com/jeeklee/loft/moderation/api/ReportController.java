package com.jeeklee.loft.moderation.api;

import com.jeeklee.loft.moderation.api.request.ReportRequest;
import com.jeeklee.loft.moderation.api.response.ReportFiledResponse;
import com.jeeklee.loft.moderation.application.service.ReportService;
import com.jeeklee.loft.moderation.domain.model.ReportId;
import java.security.Principal;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

/** {@code POST /api/reports}. */
@RestController
@ConditionalOnProperty(name = ModerationFeature.PROPERTY, havingValue = "true")
public class ReportController implements ReportApi {

    private final ReportService reports;

    public ReportController(ReportService reports) {
        this.reports = reports;
    }

    @Override
    public ResponseEntity<ReportFiledResponse> reportUser(Principal principal, ReportRequest request) {
        ReportId id = reports.file(
                MemberIds.viewer(principal),
                MemberIds.parse(request.targetUserId()),
                request.reason(),
                request.detail());
        return ResponseEntity.status(HttpStatus.CREATED).body(new ReportFiledResponse(id.value()));
    }
}
