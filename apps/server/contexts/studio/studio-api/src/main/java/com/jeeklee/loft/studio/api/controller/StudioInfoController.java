package com.jeeklee.loft.studio.api.controller;

import com.jeeklee.loft.studio.api.api.StudioInfoApi;
import com.jeeklee.loft.studio.api.response.StudioInfoResponse;
import com.jeeklee.loft.studio.application.service.StudioInfoQueries;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class StudioInfoController implements StudioInfoApi {
    private final StudioInfoQueries queries;
    private final com.jeeklee.loft.studio.application.service.StudioRegularsService regulars;

    @Override
    public StudioInfoResponse getStudioInfo(String id, java.security.Principal principal) {
        return StudioInfoResponse.of(
                queries.get(StudioIds.studio(id)),
                regulars.isRegular(StudioIds.studio(id), StudioIds.member(principal)));
    }
}
