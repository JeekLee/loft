package com.jeeklee.loft.studio.api;

import com.jeeklee.loft.studio.application.service.*;
import java.time.Clock;
import java.util.Objects;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnProperty(name = "loft.features.studio-events", havingValue = "true")
public class StudioEaselController implements StudioEaselApi {
    private final StudioEaselQueries queries;
    private final Clock clock;

    public StudioEaselController(StudioEaselQueries queries, Clock clock) {
        this.queries = queries;
        this.clock = clock;
    }

    @Override
    public StudioEasel studioEasel(String studioId) {
        var result = queries.get(StudioIds.studio(studioId));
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
