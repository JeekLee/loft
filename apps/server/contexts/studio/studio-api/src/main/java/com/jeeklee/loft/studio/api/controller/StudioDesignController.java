package com.jeeklee.loft.studio.api.controller;

import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import com.jeeklee.loft.shared.support.security.annotation.RequireAuthority;
import com.jeeklee.loft.shared.support.security.enums.Authority;
import com.jeeklee.loft.studio.api.api.StudioDesignApi;
import com.jeeklee.loft.studio.application.service.StudioDesignService;
import com.jeeklee.loft.studio.domain.model.studio.StudioDesign;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class StudioDesignController implements StudioDesignApi {
    private final StudioDesignService studioDesignService;

    @Override
    public DesignResponse putStudioDesign(@CurrentUserId String callerId, DesignRequest request) {
        return new DesignResponse(studioDesignService
                .change(StudioIds.member(callerId), StudioDesign.fromId(request.design()))
                .id());
    }

    @Override
    @RequireAuthority(Authority.ADMIN)
    public DesignResponse adminPutStudioDesign(String id, DesignRequest request) {
        return new DesignResponse(studioDesignService
                .changeAsAdmin(StudioIds.studio(id), StudioDesign.fromId(request.design()))
                .id());
    }
}
