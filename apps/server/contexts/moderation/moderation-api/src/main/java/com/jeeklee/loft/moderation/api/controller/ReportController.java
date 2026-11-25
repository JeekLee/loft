package com.jeeklee.loft.moderation.api.controller;

import com.jeeklee.loft.moderation.api.api.ReportApi;
import com.jeeklee.loft.moderation.api.request.ReportRequest;
import com.jeeklee.loft.moderation.api.response.ReportFiledResponse;
import com.jeeklee.loft.moderation.application.service.ReportService;
import com.jeeklee.loft.moderation.domain.exception.ModerationErrorCode;
import com.jeeklee.loft.moderation.domain.model.report.ReportId;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

/** {@code POST /api/reports}. */
@RestController
@RequiredArgsConstructor
public class ReportController implements ReportApi {

    private final ReportService reportService;

    @Override
    public ResponseEntity<ReportFiledResponse> reportUser(@CurrentUserId String callerId, ReportRequest request) {
        String target = request.targetUserId();
        var subject = request.subject();
        if (target == null && subject == null) throw ExceptionCreator.create(CommonErrorCode.INVALID_REQUEST);
        if ((target != null && subject != null) || (subject != null && !"DOOR_PHOTO".equals(subject.kind())))
            throw ExceptionCreator.create(ModerationErrorCode.INVALID_REPORT_SUBJECT);
        ReportId id = subject != null
                ? reportService.fileDoorPhoto(
                        MemberIds.viewer(callerId), subject.studioId(), request.reason(), request.detail())
                : reportService.file(
                        MemberIds.viewer(callerId),
                        MemberIds.parse(Objects.requireNonNull(target)),
                        request.reason(),
                        request.detail());
        return ResponseEntity.status(HttpStatus.CREATED).body(new ReportFiledResponse(id.value()));
    }
}
