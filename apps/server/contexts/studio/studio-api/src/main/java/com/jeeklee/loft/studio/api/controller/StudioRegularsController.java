package com.jeeklee.loft.studio.api.controller;

import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import com.jeeklee.loft.studio.api.api.StudioRegularsApi;
import com.jeeklee.loft.studio.api.request.StudioRegularRequest;
import com.jeeklee.loft.studio.api.response.StudioRegularsResponse;
import com.jeeklee.loft.studio.application.service.StudioRegularsPresentationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class StudioRegularsController implements StudioRegularsApi {
    private final StudioRegularsPresentationService studioRegularsPresentationService;

    @Override
    public StudioRegularsResponse getRegulars(@CurrentUserId String callerId) {
        return StudioRegularsResponse.of(studioRegularsPresentationService.myRegulars(callerId));
    }

    @Override
    public StudioRegularsResponse addRegular(@CurrentUserId String callerId, StudioRegularRequest request) {
        return StudioRegularsResponse.of(
                studioRegularsPresentationService.addRegular(callerId, request.nickname(), request.userId()));
    }

    @Override
    public ResponseEntity<Void> removeRegular(@CurrentUserId String callerId, String userId) {
        studioRegularsPresentationService.removeRegular(callerId, userId);
        return ResponseEntity.noContent().build();
    }
}
