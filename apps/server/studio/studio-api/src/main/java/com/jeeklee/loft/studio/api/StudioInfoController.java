package com.jeeklee.loft.studio.api;

import com.jeeklee.loft.studio.api.response.StudioInfoResponse;
import com.jeeklee.loft.studio.application.service.StudioInfoQueries;
import org.springframework.web.bind.annotation.RestController;

@RestController
@StudioFeature
public class StudioInfoController implements StudioInfoApi {
    private final StudioInfoQueries queries;
    private final com.jeeklee.loft.studio.application.service.StudioRegularsService regulars;

    public StudioInfoController(
            StudioInfoQueries queries, com.jeeklee.loft.studio.application.service.StudioRegularsService regulars) {
        this.queries = queries;
        this.regulars = regulars;
    }

    @Override
    public StudioInfoResponse getStudioInfo(String id, java.security.Principal principal) {
        return StudioInfoResponse.of(
                queries.get(StudioIds.studio(id)),
                regulars.isRegular(StudioIds.studio(id), StudioIds.member(principal)));
    }
}
