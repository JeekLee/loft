package com.jeeklee.loft.studio.api.controller;

import com.jeeklee.loft.studio.api.api.StudioDesignApi;
import com.jeeklee.loft.studio.application.service.StudioDesignService;
import com.jeeklee.loft.studio.domain.model.studio.StudioDesign;
import java.security.Principal;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class StudioDesignController implements StudioDesignApi {
    private final StudioDesignService studioDesignService;

    @Override
    public DesignResponse putStudioDesign(Principal principal, DesignRequest request) {
        return new DesignResponse(studioDesignService
                .change(StudioIds.member(principal), StudioDesign.fromId(request.design()))
                .id());
    }

    @Override
    public DesignResponse adminPutStudioDesign(String id, DesignRequest request) {
        return new DesignResponse(studioDesignService
                .changeAsAdmin(StudioIds.studio(id), StudioDesign.fromId(request.design()))
                .id());
    }
}
