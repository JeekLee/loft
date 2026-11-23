package com.jeeklee.loft.gathering.infrastructure.studio;

import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.studio.Studio;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;

import com.jeeklee.loft.gathering.application.port.GatheringVenues;
import com.jeeklee.loft.studio.application.service.*;
import java.util.*;
import org.springframework.stereotype.Component;

@Component
class StudioGatheringVenues implements GatheringVenues {
    private final StudioQueries studios;

    StudioGatheringVenues(StudioQueries studios) {
        this.studios = studios;
    }

    @Override
    public Optional<GatheringVenues.Studio> owned(UUID owner) {
        return studios.ownedActive(new MemberId(owner.toString())).map(s -> view(s, true));
    }

    @Override
    public Optional<GatheringVenues.Studio> recorded(String id) {
        var active = studios.active(new StudioId(id));
        return studios.recorded(new StudioId(id)).map(s -> view(s, active.isPresent()));
    }

    private GatheringVenues.Studio view(StudioView s, boolean active) {
        return new GatheringVenues.Studio(
                s.studioId().value(),
                s.kind().name(),
                s.location().floor().value(),
                s.location().slot().value(),
                s.name().value(),
                s.ownerId() == null ? null : UUID.fromString(s.ownerId().value()),
                active);
    }
}
