package com.jeeklee.loft.studio.api;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.api.request.StudioRegularRequest;
import com.jeeklee.loft.studio.api.response.StudioRegularsResponse;
import com.jeeklee.loft.studio.application.service.StudioRegularsService;
import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import com.jeeklee.loft.studio.domain.model.MemberId;
import java.security.Principal;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@StudioFeature
public class StudioRegularsController implements StudioRegularsApi {
    private final StudioRegularsService service;

    public StudioRegularsController(StudioRegularsService service) {
        this.service = service;
    }

    @Override
    public StudioRegularsResponse getRegulars(Principal principal) {
        return StudioRegularsResponse.of(service.mine(StudioIds.member(principal)));
    }

    @Override
    public StudioRegularsResponse addRegular(Principal principal, StudioRegularRequest request) {
        return StudioRegularsResponse.of(
                service.add(StudioIds.member(principal), request.nickname(), request.userId()));
    }

    @Override
    public ResponseEntity<Void> removeRegular(Principal principal, String userId) {
        MemberId member;
        try {
            member = new MemberId(userId);
        } catch (IllegalArgumentException e) {
            throw ExceptionCreator.create(StudioErrorCode.INVALID_REGULAR);
        }
        service.remove(StudioIds.member(principal), member);
        return ResponseEntity.noContent().build();
    }
}
