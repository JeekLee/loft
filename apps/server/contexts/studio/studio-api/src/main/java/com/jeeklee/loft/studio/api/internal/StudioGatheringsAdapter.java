package com.jeeklee.loft.studio.api.internal;

import com.jeeklee.loft.studio.application.service.StudioEventService;

@org.springframework.stereotype.Component
@lombok.RequiredArgsConstructor
public class StudioGatheringsAdapter implements StudioGatherings {
    private final StudioEventService studioEventService;

    @Override
    public Visit studioToVisit(String id) {
        return studioEventService
                .studioToVisit(id)
                .map(studio -> new Visit(studio, null, null, null))
                .orElseGet(() -> {
                    var error = StudioEventService.unavailableVisit();
                    return new Visit(null, error.code(), error.message(), error.type());
                });
    }
}
