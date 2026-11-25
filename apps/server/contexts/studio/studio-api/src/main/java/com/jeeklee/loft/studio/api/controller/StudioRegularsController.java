package com.jeeklee.loft.studio.api.controller;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.api.api.StudioRegularsApi;
import com.jeeklee.loft.studio.api.request.StudioRegularRequest;
import com.jeeklee.loft.studio.api.response.StudioRegularsResponse;
import com.jeeklee.loft.studio.application.service.StudioRegularsService;
import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import java.security.Principal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class StudioRegularsController implements StudioRegularsApi {
    private final StudioRegularsService studioRegularsService;

    @Override
    public StudioRegularsResponse getRegulars(Principal principal) {
        return StudioRegularsResponse.of(studioRegularsService.mine(StudioIds.member(principal)));
    }

    @Override
    public StudioRegularsResponse addRegular(Principal principal, StudioRegularRequest request) {
        return StudioRegularsResponse.of(
                studioRegularsService.add(StudioIds.member(principal), request.nickname(), request.userId()));
    }

    @Override
    public ResponseEntity<Void> removeRegular(Principal principal, String userId) {
        MemberId member;
        try {
            member = new MemberId(userId);
        } catch (IllegalArgumentException e) {
            throw ExceptionCreator.create(StudioErrorCode.INVALID_REGULAR);
        }
        studioRegularsService.remove(StudioIds.member(principal), member);
        return ResponseEntity.noContent().build();
    }
}
