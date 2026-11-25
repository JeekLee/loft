package com.jeeklee.loft.studio.api.controller;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import com.jeeklee.loft.studio.api.api.StudioRegularsApi;
import com.jeeklee.loft.studio.api.request.StudioRegularRequest;
import com.jeeklee.loft.studio.api.response.StudioRegularsResponse;
import com.jeeklee.loft.studio.application.service.StudioRegularsService;
import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class StudioRegularsController implements StudioRegularsApi {
    private final StudioRegularsService studioRegularsService;

    @Override
    public StudioRegularsResponse getRegulars(@CurrentUserId String callerId) {
        return StudioRegularsResponse.of(studioRegularsService.mine(StudioIds.member(callerId)));
    }

    @Override
    public StudioRegularsResponse addRegular(@CurrentUserId String callerId, StudioRegularRequest request) {
        return StudioRegularsResponse.of(
                studioRegularsService.add(StudioIds.member(callerId), request.nickname(), request.userId()));
    }

    @Override
    public ResponseEntity<Void> removeRegular(@CurrentUserId String callerId, String userId) {
        MemberId member;
        try {
            member = new MemberId(userId);
        } catch (IllegalArgumentException e) {
            throw ExceptionCreator.create(StudioErrorCode.INVALID_REGULAR);
        }
        studioRegularsService.remove(StudioIds.member(callerId), member);
        return ResponseEntity.noContent().build();
    }
}
