package com.jeeklee.loft.studio.api;

import com.jeeklee.loft.studio.api.response.StudioInfoResponse;
import com.jeeklee.loft.studio.application.service.StudioInfoQueries;
import org.springframework.web.bind.annotation.RestController;

@RestController
@StudioFeature
public class StudioInfoController implements StudioInfoApi {
    private final StudioInfoQueries queries;

    public StudioInfoController(StudioInfoQueries queries) {
        this.queries = queries;
    }

    @Override
    public StudioInfoResponse getStudioInfo(String id) {
        return StudioInfoResponse.of(queries.get(StudioIds.studio(id)));
    }
}
