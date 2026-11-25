package com.jeeklee.loft.moderation.api.controller;

import com.jeeklee.loft.moderation.api.api.ReportApi;
import com.jeeklee.loft.moderation.api.request.ReportRequest;
import com.jeeklee.loft.moderation.api.response.ReportFiledResponse;
import com.jeeklee.loft.moderation.application.service.ReportService;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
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
        var subject = request.subject();
        String id = reportService.file(
                callerId,
                request.targetUserId(),
                subject == null ? null : subject.kind(),
                subject == null ? null : subject.studioId(),
                request.reason(),
                request.detail());
        return ResponseEntity.status(HttpStatus.CREATED).body(new ReportFiledResponse(id));
    }
}
