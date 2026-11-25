package com.jeeklee.loft.studio.api.controller;

import com.jeeklee.loft.studio.api.api.StudioEaselApi;
import com.jeeklee.loft.studio.application.service.*;
import java.time.Clock;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class StudioEaselController implements StudioEaselApi {
    private final StudioEaselPresentationService studioEaselPresentationService;
    private final Clock clock;

    @Override
    public StudioEasel studioEasel(String studioId) {
        var result = studioEaselPresentationService.getEasel(studioId);
        var studio = result.active().studio();
        var owner = Objects.requireNonNull(result.active().owner());

        return new StudioEasel(
                studioId,
                studio.name(),
                studio.floor(),
                studio.slot(),
                studio.doorIntro().isEmpty() ? null : studio.doorIntro(),
                new EaselOwner(Objects.requireNonNull(studio.ownerId()), owner.name(), owner.tag()),
                studio.doorPhotoVersion(),
                result.items().stream().map(StudioAnnouncementController::item).toList(),
                result.nextChangeAt(),
                clock.instant());
    }
}
