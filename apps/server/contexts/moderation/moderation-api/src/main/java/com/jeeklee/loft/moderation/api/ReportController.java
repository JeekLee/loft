package com.jeeklee.loft.moderation.api;

import com.jeeklee.loft.moderation.api.request.ReportRequest;
import com.jeeklee.loft.moderation.api.response.ReportFiledResponse;
import com.jeeklee.loft.moderation.application.service.ReportService;
import com.jeeklee.loft.moderation.domain.exception.ModerationErrorCode;
import com.jeeklee.loft.moderation.domain.model.report.ReportId;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.security.Principal;
import java.util.Objects;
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
        String target = request.targetUserId();
        var subject = request.subject();
        if (target == null && subject == null) throw ExceptionCreator.create(CommonErrorCode.INVALID_REQUEST);
        if ((target != null && subject != null) || (subject != null && !"DOOR_PHOTO".equals(subject.kind())))
            throw ExceptionCreator.create(ModerationErrorCode.INVALID_REPORT_SUBJECT);
        ReportId id = subject != null
                ? reports.fileDoorPhoto(
                        MemberIds.viewer(principal), subject.studioId(), request.reason(), request.detail())
                : reports.file(
                        MemberIds.viewer(principal),
                        MemberIds.parse(Objects.requireNonNull(target)),
                        request.reason(),
                        request.detail());
        return ResponseEntity.status(HttpStatus.CREATED).body(new ReportFiledResponse(id.value()));
    }
}
