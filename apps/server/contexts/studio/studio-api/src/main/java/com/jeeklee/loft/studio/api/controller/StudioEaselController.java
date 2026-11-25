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
    private final StudioEaselQueries studioEaselQueries;
    private final Clock clock;

    @Override
    public StudioEasel studioEasel(String studioId) {
        var result = studioEaselQueries.get(StudioIds.studio(studioId));
        var studio = result.active().studio();
        var owner = Objects.requireNonNull(result.active().owner());
        var content = result.announcements();
        return new StudioEasel(
                studioId,
                studio.name().value(),
                studio.location().floor().value(),
                studio.location().slot().value(),
                studio.doorIntro().value().isEmpty() ? null : studio.doorIntro().value(),
                new EaselOwner(Objects.requireNonNull(studio.ownerId()).value(), owner.name(), owner.tag()),
                studio.doorPhotoVersion(),
                content.items().stream()
                        .map(a -> StudioAnnouncementController.item(a, clock))
                        .toList(),
                content.nextChangeAt(),
                clock.instant());
    }
}
