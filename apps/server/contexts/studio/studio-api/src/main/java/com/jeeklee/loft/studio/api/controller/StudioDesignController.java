package com.jeeklee.loft.studio.api.controller;

import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import com.jeeklee.loft.shared.support.security.annotation.RequireAuthority;
import com.jeeklee.loft.shared.support.security.enums.Authority;
import com.jeeklee.loft.studio.api.api.StudioDesignApi;
import com.jeeklee.loft.studio.application.service.StudioDesignService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class StudioDesignController implements StudioDesignApi {
    private final StudioDesignService studioDesignService;

    @Override
    public DesignResponse putStudioDesign(@CurrentUserId String callerId, DesignRequest request) {
        return new DesignResponse(studioDesignService.changeDesign(callerId, request.design()));
    }

    @Override
    @RequireAuthority(Authority.ADMIN)
    public DesignResponse adminPutStudioDesign(String id, DesignRequest request) {
        return new DesignResponse(studioDesignService.changeDesignAsAdmin(id, request.design()));
    }
}
