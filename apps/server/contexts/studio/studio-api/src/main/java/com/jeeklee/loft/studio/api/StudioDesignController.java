package com.jeeklee.loft.studio.api;

import com.jeeklee.loft.studio.application.service.StudioDesignService;
import com.jeeklee.loft.studio.domain.model.studio.StudioDesign;
import java.security.Principal;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class StudioDesignController implements StudioDesignApi {
    private final StudioDesignService designs;

    public StudioDesignController(StudioDesignService designs) {
        this.designs = designs;
    }

    @Override
    public DesignResponse putStudioDesign(Principal principal, DesignRequest request) {
        return new DesignResponse(designs.change(StudioIds.member(principal), StudioDesign.fromId(request.design()))
                .id());
    }

    @Override
    public DesignResponse adminPutStudioDesign(String id, DesignRequest request) {
        return new DesignResponse(designs.changeAsAdmin(StudioIds.studio(id), StudioDesign.fromId(request.design()))
                .id());
    }
}
